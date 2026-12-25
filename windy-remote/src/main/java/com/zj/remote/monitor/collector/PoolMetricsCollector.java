package com.zj.remote.monitor.collector;

import com.zj.common.concurrent.RecentWindow;
import com.zj.common.concurrent.WindyThreadPool;
import com.zj.contract.model.monitor.ClientPoolMetric;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadPoolExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 进程内线程池指标采集。master 与 client 各持有一份，采集的是本进程的池。
 *
 * <p>不标 {@code @Component}：三个进程都会扫描 com.zj.remote，而 console 不展示池指标、
 * 也没有以 WindyThreadPool 类型注册的池，自动装配过来只会得到一个空采集器并白跑采样。
 * 由需要它的进程在自己的 ThreadPoolConfig 里声明。</p>
 *
 * <p>数据分三类，来源不同：</p>
 * <ul>
 *   <li>瞬时值（线程数、活跃数、排队数、完成数、拒绝数）在请求到达时现读。ThreadPoolExecutor
 *       的这些 getter 都是 O(1) 的估算值，不会阻塞池，没必要缓存</li>
 *   <li>等待时长、窗口拒绝、吞吐、慢任务由 {@link WindyThreadPool} 内的 5 分钟滚动窗口在
 *       任务执行路径上直接记录，不依赖采样时机</li>
 *   <li>队列水位峰值与死锁数必须后台采样才能拿到。队列尖峰在两次拉取之间就消失了，
 *       死锁检测要遍历线程栈，都不能放在请求路径上</li>
 * </ul>
 *
 * <p>只统计 WindyThreadPool 类型的 bean。Tomcat 工作线程、GC 线程这些不归池配置管的
 * 线程由 jvmThreadCount 与 managedThreadCount 的差值体现。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Slf4j
public class PoolMetricsCollector {

  /**
   * 采样间隔：30 秒。比 console 的拉取频率高一个量级，保证队列尖峰不会漏掉
   */
  private static final long SAMPLING_INTERVAL_MILLIS = 30_000L;

  /**
   * 首次采样延迟：进程启动后尽快建立水位基线，不必等满一个采样周期
   */
  private static final long SAMPLING_INITIAL_DELAY_MILLIS = 5_000L;

  /**
   * 队列水位滚动窗口：5 分钟，与等待/拒绝窗口一致
   */
  private static final int QUEUE_WINDOW_SECONDS = RecentWindow.DEFAULT_WINDOW_SECONDS;

  private static final DateTimeFormatter TIME_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

  private static final String STATE_IDLE = "IDLE";
  private static final String STATE_HEALTHY = "HEALTHY";
  private static final String STATE_BUSY = "BUSY";
  private static final String STATE_SATURATED = "SATURATED";
  private static final String STATE_REJECTING = "REJECTING";

  private final List<WindyThreadPool> threadPools;
  private final ConcurrentHashMap<String, RecentWindow> queueWindows = new ConcurrentHashMap<>();

  /**
   * 死锁数由采样线程写入，请求线程只读
   */
  private volatile int deadlockedThreadCount;

  public PoolMetricsCollector(List<WindyThreadPool> threadPools) {
    this.threadPools = threadPools;
    log.info("pool metrics collector registered pools={}", threadPools.size());
  }

  /**
   * 后台采样：队列水位（5 分钟滚动峰值）、死锁线程数。
   * 心跳类任务，异常不能穿出去，否则 Spring 会把后续调度一起停掉
   */
  @Scheduled(fixedDelay = SAMPLING_INTERVAL_MILLIS, initialDelay = SAMPLING_INITIAL_DELAY_MILLIS)
  public void sampling() {
    if (threadPools.isEmpty()) {
      return;
    }
    try {
      for (WindyThreadPool pool : threadPools) {
        String name = poolName(pool);
        queueWindows.computeIfAbsent(name, key -> new RecentWindow(QUEUE_WINDOW_SECONDS))
            .record(pool.getQueueSize());
      }
      deadlockedThreadCount = countDeadlockedThreads();
    } catch (Exception e) {
      log.warn("collect pool metrics error", e);
    }
  }

  /**
   * 组装一次完整快照，供实例信息接口调用
   */
  public ThreadPoolCollect collect() {
    ThreadPoolCollect collect = new ThreadPoolCollect();
    ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
    collect.setJvmThreadCount(threadBean.getThreadCount());
    collect.setPeakThreadCount(threadBean.getPeakThreadCount());
    collect.setTotalStartedThreadCount(threadBean.getTotalStartedThreadCount());
    collect.setDaemonThreadCount(threadBean.getDaemonThreadCount());
    collect.setDeadlockedThreadCount(deadlockedThreadCount);
    collect.setCollectTime(LocalDateTime.now().format(TIME_FORMATTER));
    collect.setCollectEpochMs(System.currentTimeMillis());

    List<ClientPoolMetric> metrics = new ArrayList<>(threadPools.size());
    int managedThreadCount = 0;
    for (WindyThreadPool pool : threadPools) {
      ClientPoolMetric metric = collectPool(pool);
      managedThreadCount += metric.getPoolSize();
      metrics.add(metric);
    }
    metrics.sort(Comparator.comparing(ClientPoolMetric::getName));
    collect.setManagedThreadCount(managedThreadCount);
    collect.setPools(metrics);
    return collect;
  }

  private ClientPoolMetric collectPool(WindyThreadPool pool) {
    ClientPoolMetric metric = new ClientPoolMetric();
    String name = poolName(pool);
    metric.setName(name);
    metric.setCorePoolSize(pool.getCorePoolSize());
    metric.setMaxPoolSize(pool.getMaxPoolSize());

    ThreadPoolExecutor executor = pool.getThreadPoolExecutor();
    BlockingQueue<Runnable> queue = executor.getQueue();
    int queueSize = queue.size();
    //无界队列的 remainingCapacity 是 Integer.MAX_VALUE 量级，这里用 long 求和再判上限，
    //否则 size 加剩余容量会溢出成负数，界面上的容量条会画反
    long capacity = (long) queueSize + queue.remainingCapacity();
    int queueCapacity = capacity >= Integer.MAX_VALUE ? -1 : (int) capacity;

    int poolSize = executor.getPoolSize();
    int activeCount = executor.getActiveCount();
    metric.setPoolSize(poolSize);
    metric.setActiveCount(activeCount);
    metric.setIdleCount(Math.max(0, poolSize - activeCount));
    metric.setQueueSize(queueSize);
    metric.setQueueCapacity(queueCapacity);
    metric.setQueueRemaining(queueCapacity < 0 ? -1 : Math.max(0, queueCapacity - queueSize));
    metric.setLargestPoolSize(executor.getLargestPoolSize());
    metric.setCompletedTaskCount(executor.getCompletedTaskCount());
    metric.setRejectedCount(pool.getRejectedCount());
    metric.setSlowTaskCount(pool.getSlowTaskCount());
    metric.setSlowTaskThresholdMillis(pool.getSlowTaskThresholdMillis());
    metric.setWaitMsAvg(pool.getWaitMsAvg());
    metric.setWaitMsMax(pool.getWaitMsMax());
    metric.setRecentRejectedCount(pool.getRecentRejectedCount());
    metric.setRecentCompletedCount(pool.getRecentCompletedCount());
    metric.setRecentCompletedPerMin(pool.getRecentCompletedPerMin());
    metric.setRecentSlowCount(pool.getRecentSlowCount());

    int queueWatermark = queueSize;
    RecentWindow queueWindow = queueWindows.get(name);
    if (queueWindow != null) {
      long windowMax = queueWindow.snapshot().getMax();
      queueWatermark = (int) Math.min(Integer.MAX_VALUE, Math.max((long) queueSize, windowMax));
    }
    metric.setQueueWatermark(queueWatermark);
    metric.setState(resolveState(metric));
    return metric;
  }

  /**
   * 状态是给界面直接用的结论，不让人对着四个数字自己换算：
   * 窗口内拒绝过就是 REJECTING，队列满或线程顶满且有积压是 SATURATED，有排队是 BUSY，空闲是 IDLE
   */
  private String resolveState(ClientPoolMetric metric) {
    if (metric.getRecentRejectedCount() != null && metric.getRecentRejectedCount() > 0) {
      return STATE_REJECTING;
    }
    Integer queueCapacity = metric.getQueueCapacity();
    boolean queueFull = queueCapacity != null && queueCapacity > 0
        && metric.getQueueSize() >= queueCapacity;
    Integer maxPoolSize = metric.getMaxPoolSize();
    boolean threadsExhausted = maxPoolSize != null && maxPoolSize > 0
        && metric.getActiveCount() >= maxPoolSize && metric.getQueueSize() > 0;
    if (queueFull || threadsExhausted) {
      return STATE_SATURATED;
    }
    if (metric.getQueueSize() > 0) {
      return STATE_BUSY;
    }
    if (metric.getActiveCount() == 0) {
      return STATE_IDLE;
    }
    return STATE_HEALTHY;
  }

  private String poolName(WindyThreadPool pool) {
    String prefix = pool.getThreadNamePrefix();
    return prefix == null ? "unknown-pool" : prefix;
  }

  /**
   * 死锁检测要遍历线程栈，只会在这里的后台线程上调用；
   * 虚拟机不支持 synchronizer 监控时返回 0 而不是抛异常
   */
  private int countDeadlockedThreads() {
    ThreadMXBean threadBean = ManagementFactory.getThreadMXBean();
    if (!threadBean.isSynchronizerUsageSupported()) {
      return 0;
    }
    long[] deadlocked = threadBean.findDeadlockedThreads();
    return deadlocked == null ? 0 : deadlocked.length;
  }
}
