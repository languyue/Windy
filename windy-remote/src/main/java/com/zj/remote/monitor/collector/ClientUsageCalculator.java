package com.zj.remote.monitor.collector;

import com.zj.contract.model.monitor.ClientPoolMetric;
import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PoolUsage;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 实例（client / master）使用率计算。
 *
 * <p>单池容量使用率 = max(线程利用率, 队列利用率)：线程利用率 = active / maxPoolSize，
 * 队列利用率 = queue / queueCapacity（有界队列）。ThreadPoolExecutor 的机制是核心线程
 * 占满后先入队、队列满了才扩到 max，线程与队列是两个独立维度，不能相加后再除以 max：
 * 那会把"线程刚满、队列才用 20%"误判成 100% 超载，也让不同队列长度的池无法横向比较。</p>
 *
 * <p>饱和判定与真实拒绝条件对齐：队列已满，或线程已顶到 max 且仍有任务在排队。</p>
 *
 * <p>整体使用率取所有业务池容量使用率的最大值，不做平均：一条流水线同一时刻只占一个节点，
 * 不同阶段落在不同池里，任一池打满就会卡住整条链路；平均会让已饱和的池被空闲池稀释。</p>
 *
 * <p>基础设施池不参与计算：它们是单线程 + 合并队列，语义是"合并请求"而不是"排队"。
 * 状态轮询池（query-loop）单独展示，不推进业务使用率与等级：轮询池的压力只影响状态回执延迟，
 * 不代表业务过载。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
public final class ClientUsageCalculator {

  /**
   * 不参与业务使用率的池：事件派发（CallerRuns 兜底）、插件刷新与通知重试（单飞 + 队列 1）
   */
  private static final Set<String> INFRASTRUCTURE_POOLS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("pipeline-event-", "plugin-refresh-", "notify-persist-")));

  /**
   * 状态轮询池：它轮询的节点同时也在 waitQuerySize 里，计入在途会重复；
   * 它的压力也只影响状态回执延迟，不参与业务使用率、瓶颈池与等级判定
   */
  private static final String QUERY_LOOP_POOL = "query-loop-thread-";

  private static final String STATE_REJECTING = "REJECTING";
  private static final String LEVEL_IDLE = "IDLE";
  private static final String LEVEL_NORMAL = "NORMAL";
  private static final String LEVEL_BUSY = "BUSY";
  private static final String LEVEL_SATURATED = "SATURATED";
  private static final String LEVEL_REJECTING = "REJECTING";

  /**
   * 容量使用率 70% 起算繁忙：再往上只剩不到三成余量，突发流量会直接进入排队或扩容
   */
  private static final int BUSY_PRESSURE = 70;

  private static final int FULL_PERCENT = 100;

  private ClientUsageCalculator() {
  }

  /**
   * @param collect       池指标快照，采集失败时为 null
   * @param waitQuerySize DelayQueue 中等待状态回执的节点数（含 WAIT 节点）
   * @param waitNodeSize  WAIT 节点中正在等待计时的数量（waitQuerySize 的子集）
   * @return 采集不可用时返回 null，调用方按"监控不可用"处理，而不是按 0% 处理
   */
  public static ClientUsage calculate(ThreadPoolCollect collect, Integer waitQuerySize,
      Integer waitNodeSize) {
    if (Objects.isNull(collect) || Objects.isNull(collect.getPools())
        || collect.getPools().isEmpty()) {
      return null;
    }
    int waitQuery = zeroIfNull(waitQuerySize);
    int waitNode = zeroIfNull(waitNodeSize);
    List<PoolUsage> poolUsages = new ArrayList<>();
    int sumActive = 0;
    int sumCore = 0;
    int sumMax = 0;
    int sumQueue = 0;
    int maxCapacity = 0;
    String bottleneck = null;
    boolean rejecting = false;
    boolean saturatedAny = false;
    long recentRejected = 0L;
    long recentCompletedPerMin = 0L;
    long recentSlow = 0L;
    long recentWaitMaxMs = 0L;

    for (ClientPoolMetric pool : collect.getPools()) {
      if (Objects.isNull(pool) || INFRASTRUCTURE_POOLS.contains(pool.getName())) {
        continue;
      }
      Integer maxPoolSize = pool.getMaxPoolSize();
      if (Objects.isNull(maxPoolSize) || maxPoolSize <= 0) {
        continue;
      }
      int active = zeroIfNull(pool.getActiveCount());
      int queue = zeroIfNull(pool.getQueueSize());
      int core = zeroIfNull(pool.getCorePoolSize());
      boolean polling = QUERY_LOOP_POOL.equals(pool.getName());
      Integer queueCapacity = pool.getQueueCapacity();

      int threadUtilization = Math.min(FULL_PERCENT, active * FULL_PERCENT / maxPoolSize);
      Integer coreUtilization = core > 0 ? active * FULL_PERCENT / core : null;
      int queueUtilization = -1;
      boolean queueFull = false;
      if (Objects.nonNull(queueCapacity) && queueCapacity > 0) {
        queueUtilization = Math.min(FULL_PERCENT, queue * FULL_PERCENT / queueCapacity);
        queueFull = queue >= queueCapacity;
      }
      int capacity = Math.max(threadUtilization, Math.max(queueUtilization, 0));
      boolean saturated = queueFull || (active >= maxPoolSize && queue > 0);

      PoolUsage usage = new PoolUsage();
      usage.setName(pool.getName());
      usage.setActiveCount(active);
      usage.setQueueSize(queue);
      usage.setMaxPoolSize(maxPoolSize);
      usage.setCorePoolSize(core);
      usage.setQueueCapacity(queueCapacity);
      usage.setThreadUtilizationPercent(threadUtilization);
      usage.setCoreUtilizationPercent(coreUtilization);
      usage.setQueueUtilizationPercent(queueUtilization);
      usage.setCapacityPercent(capacity);
      //兼容别名，旧版界面读 pressurePercent
      usage.setPressurePercent(capacity);
      usage.setSaturated(saturated);
      usage.setPollingPool(polling);
      poolUsages.add(usage);

      if (polling) {
        continue;
      }
      sumActive += active;
      sumCore += core;
      sumMax += maxPoolSize;
      sumQueue += queue;
      if (capacity > maxCapacity) {
        maxCapacity = capacity;
        bottleneck = pool.getName();
      }
      if (saturated) {
        saturatedAny = true;
      }
      boolean poolRejected = Objects.nonNull(pool.getRecentRejectedCount())
          ? pool.getRecentRejectedCount() > 0
          : STATE_REJECTING.equals(pool.getState());
      if (poolRejected) {
        rejecting = true;
      }
      recentRejected += longIfNull(pool.getRecentRejectedCount());
      recentCompletedPerMin += longIfNull(pool.getRecentCompletedPerMin());
      recentSlow += longIfNull(pool.getRecentSlowCount());
      long waitMax = longIfNull(pool.getWaitMsMax());
      if (waitMax > recentWaitMaxMs) {
        recentWaitMaxMs = waitMax;
      }
    }
    //一个业务池都没扫到说明快照结构不对，此时给 0% 会误导成"完全空闲"
    if (poolUsages.isEmpty()) {
      return null;
    }

    poolUsages.sort(Comparator.comparing(PoolUsage::getCapacityPercent).reversed());

    ClientUsage clientUsage = new ClientUsage();
    clientUsage.setUsagePercent(Math.min(FULL_PERCENT, maxCapacity));
    clientUsage.setBottleneckPool(bottleneck);
    clientUsage.setResourceUsagePercent(
        sumMax == 0 ? 0 : Math.min(FULL_PERCENT, sumActive * FULL_PERCENT / sumMax));
    clientUsage.setCoreUsagePercent(
        sumCore == 0 ? 0 : Math.min(FULL_PERCENT, sumActive * FULL_PERCENT / sumCore));
    clientUsage.setInFlightTaskCount(Math.max(waitQuery, waitNode) + sumActive);
    clientUsage.setWaitQuerySize(waitQuery);
    clientUsage.setWaitNodeSize(waitNode);
    clientUsage.setRecentRejectedCount(recentRejected);
    clientUsage.setRecentCompletedPerMin(recentCompletedPerMin);
    clientUsage.setRecentSlowCount(recentSlow);
    clientUsage.setRecentWaitMaxMs(recentWaitMaxMs);
    clientUsage.setLevel(resolveLevel(rejecting, saturatedAny, maxCapacity, sumActive, sumQueue,
        waitQuery + waitNode));
    clientUsage.setPools(poolUsages);
    return clientUsage;
  }

  /**
   * 拒绝优先于压力：窗口内被拒或丢弃过任务，说明容量已经真实不够，
   * 此时百分比可能因为拒绝得太快而回落，只看百分比会漏掉这次过载
   */
  private static String resolveLevel(boolean rejecting, boolean saturatedAny, int maxCapacity,
      int sumActive, int sumQueue, int totalWaitSize) {
    if (rejecting) {
      return LEVEL_REJECTING;
    }
    if (saturatedAny || maxCapacity >= FULL_PERCENT) {
      return LEVEL_SATURATED;
    }
    if (maxCapacity >= BUSY_PRESSURE) {
      return LEVEL_BUSY;
    }
    if (maxCapacity == 0 && sumActive == 0 && totalWaitSize == 0 && sumQueue == 0) {
      return LEVEL_IDLE;
    }
    return LEVEL_NORMAL;
  }

  private static int zeroIfNull(Integer value) {
    return Objects.isNull(value) ? 0 : value;
  }

  private static long longIfNull(Long value) {
    return Objects.isNull(value) ? 0L : value;
  }
}
