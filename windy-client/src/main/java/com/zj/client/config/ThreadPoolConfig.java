package com.zj.client.config;

import com.zj.remote.monitor.collector.PoolMetricsCollector;
import com.zj.common.concurrent.WindyThreadPool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.concurrent.RejectedExecutionHandler;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * client 的线程池按资源类型划分，同一个池里的任务应该在同一类资源上排队：
 * 阻塞远端的（部署/合并）、吃 CPU 的（编译/生成）、等外部 IO 的（用例/脚本）互不挤占。
 * 队列长度必须小于 maxPoolSize 有意义的前提，否则扩容条件永远等不到，实际并发只有 core。
 *
 * @author guyuelan
 * @since 2023/4/14
 */
@Slf4j
@Configuration
public class ThreadPoolConfig {

  private final GlobalEnvConfig globalEnvConfig;

  public ThreadPoolConfig(GlobalEnvConfig globalEnvConfig) {
    this.globalEnvConfig = globalEnvConfig;
  }

  /**
   * 编译与代码生成都是 CPU 密集型，池上限跟着核数走；容器里核数可能报的是宿主机核数，再设个顶
   */
  private static final int CPU_CORES = Runtime.getRuntime().availableProcessors();
  private static final int CPU_BOUND_CORE = Math.min(8, Math.max(2, CPU_CORES));
  private static final int CPU_BOUND_MAX = Math.min(16, CPU_BOUND_CORE * 2);

  /**
   * 流水线编排池：只放投递类短动作（HTTP、等待、构建、用例）。
   * 部署与合并会在触发线程上同步等远端，不能留在这里
   */
  @Bean("pipelinePool")
  public WindyThreadPool getPipelineExecutor() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(10);
    windyThreadPool.setMaxPoolSize(30);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("pipeline-thread-");
    return windyThreadPool;
  }

  /**
   * 长时间阻塞池：部署要等远端脚本结束（分钟级且时长不可控），合并要等 git 拉取、推送。
   * 和编排池共用时，几个部署节点就能把后续节点的投递全部堵在队列里
   */
  @Bean("longRunningPool")
  public WindyThreadPool getLongRunningPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(5);
    windyThreadPool.setMaxPoolSize(10);
    windyThreadPool.setTimeout(30 * 60L);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(50);
    windyThreadPool.setThreadNamePrefix("long-running-");
    return windyThreadPool;
  }

  /**
   * 状态轮询池：每 5 秒一轮，必须独占，不能被长任务挤占
   */
  @Bean("loopQueryPool")
  public WindyThreadPool getQueryLooperExecutor() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(20);
    windyThreadPool.setMaxPoolSize(80);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("query-loop-thread-");
    return windyThreadPool;
  }

  /**
   * CPU 密集型：编译打包与代码生成都会拉起子进程吃满单核。
   * 拆成两个池只是把同一份 CPU 竞争藏起来，合并后才能按机器实际能力限流
   */
  @Bean("cpuBoundPool")
  public WindyThreadPool getCpuBoundPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(CPU_BOUND_CORE);
    windyThreadPool.setMaxPoolSize(CPU_BOUND_MAX);
    windyThreadPool.setTimeout(30 * 60L);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(50);
    windyThreadPool.setThreadNamePrefix("cpu-bound-");
    return windyThreadPool;
  }

  /**
   * 二方包生成池：代码生成后要同步跑 mvn deploy（阻塞分钟级），必须与编译池隔离，
   * 避免生成部署的长任务把流水线编译线程占满；队列满时由调用方快速失败并回写记录
   */
  @Bean("generatePool")
  public WindyThreadPool getGeneratePool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(2);
    windyThreadPool.setMaxPoolSize(4);
    windyThreadPool.setTimeout(30 * 60L);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(20);
    windyThreadPool.setThreadNamePrefix("generate-");
    return windyThreadPool;
  }

  /**
   * 代码构建编译池：并发数由构建槽位上限决定，核心线程与最大线程相同，
   * 真正的并发闸门在 BuildSlotPool（占满即排队），这里只负责提供工作线程
   */
  @Bean("buildPool")
  public WindyThreadPool getBuildPool() {
    int maxConcurrency = globalEnvConfig.getBuildMaxConcurrency();
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(maxConcurrency);
    windyThreadPool.setMaxPoolSize(maxConcurrency);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(50);
    windyThreadPool.setThreadNamePrefix("build-worker-");
    return windyThreadPool;
  }

  /**
   * 构建准备池：git 拉取/克隆与产物定位都在等待远端或磁盘的阻塞 IO，
   * 不能占用编译线程，否则还在拉代码的构建会把编译槽位全部占掉
   */
  @Bean("buildIoPool")
  public WindyThreadPool getBuildIoPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(4);
    windyThreadPool.setMaxPoolSize(8);
    windyThreadPool.setTimeout(60L);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("build-io-");
    return windyThreadPool;
  }

  /**
   * docker 构建与推送池：阻塞等待 docker daemon 与镜像仓库，和编译/编排完全隔离
   */
  @Bean("dockerBuildPool")
  public WindyThreadPool getDockerBuildPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(2);
    windyThreadPool.setMaxPoolSize(2);
    windyThreadPool.setTimeout(60L);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(50);
    windyThreadPool.setThreadNamePrefix("docker-build-");
    return windyThreadPool;
  }

  /**
   * 外部 IO 池：用例执行点、异步用例、失败后的清理都在等 HTTP 或脚本返回，
   * 单个任务最长会等 5 分钟，并发度要按同时在跑的用例数配
   */
  @Bean("externalIoPool")
  public WindyThreadPool getExternalIoPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(20);
    windyThreadPool.setMaxPoolSize(40);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("external-io-");
    return windyThreadPool;
  }

  /**
   * 流水线状态事件的派发线程。必须单线程：AsyncEventBus 会并发执行订阅者，
   * 而同一节点的 CREATE 与 UPDATE 顺序不能乱。
   * 队列扛不住时退回调用者线程执行，宁可慢也不能丢终态事件
   * */
  @Bean("eventBusPool")
  public WindyThreadPool getEventBusPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(1);
    windyThreadPool.setMaxPoolSize(1);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(1000);
    windyThreadPool.setThreadNamePrefix("pipeline-event-");
    windyThreadPool.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
    return windyThreadPool;
  }

  /**
   * 插件拉取单独成池，避免 master 广播触发的刷新与定时轮询抢同一个线程，
   * 也避免刷新任务被业务线程池的长任务阻塞。队列只有1，重复请求直接合并
   */
  @Bean("pluginRefreshPool")
  public WindyThreadPool getPluginRefreshPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(1);
    windyThreadPool.setMaxPoolSize(1);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(1);
    windyThreadPool.setThreadNamePrefix("plugin-refresh-");
    windyThreadPool.setRejectedExecutionHandler(discardOldestCounter(windyThreadPool));
    return windyThreadPool;
  }

  /**
   * 通知补偿重试单独成池：单条通知要等一次 HTTP 超时，不能占用调度线程，
   * 否则每 5 秒一次的插件同步会被一起堵死。队列只有1，重试任务本身也会单飞
   */
  @Bean("notifyPersistPool")
  public WindyThreadPool getNotifyPersistPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(1);
    windyThreadPool.setMaxPoolSize(1);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(1);
    windyThreadPool.setThreadNamePrefix("notify-persist-");
    windyThreadPool.setRejectedExecutionHandler(discardOldestCounter(windyThreadPool));
    return windyThreadPool;
  }

  /**
   * 等待节点的计时器：schedule 只占一个延迟队列槽位，到点才唤醒，
   * 不需要为每个等待中的节点占住一个业务线程
   */
  @Bean(value = "delayTriggerScheduler", destroyMethod = "shutdown")
  public ScheduledExecutorService getDelayTriggerScheduler() {
    AtomicInteger threadIndex = new AtomicInteger();
    ThreadFactory threadFactory = task -> {
      Thread thread = new Thread(task, "delay-trigger-" + threadIndex.getAndIncrement());
      thread.setDaemon(true);
      return thread;
    };
    return new ScheduledThreadPoolExecutor(2, threadFactory);
  }

  /**
   * 池指标采集器：显式声明而不是靠 @Component。console 也扫 com.zj.remote，
   * 自动装配会让它拿到一个空采集器并白跑 30 秒一次的采样
   */
  @Bean
  public PoolMetricsCollector poolMetricsCollector(List<WindyThreadPool> threadPools) {
    return new PoolMetricsCollector(threadPools);
  }

  /**
   * DiscardOldestPolicy 丢任务时不给任何信号，监控上永远是 0；这里保留丢弃最老任务的语义，
   * 只额外把丢弃次数报给池自己
   */
  private RejectedExecutionHandler discardOldestCounter(WindyThreadPool pool) {
    return (task, executor) -> {
      if (executor.isShutdown()) {
        return;
      }
      executor.getQueue().poll();
      pool.markTaskDiscarded();
      executor.execute(task);
    };
  }
}
