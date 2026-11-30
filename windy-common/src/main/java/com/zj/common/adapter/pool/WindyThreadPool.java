package com.zj.common.adapter.pool;

import com.alibaba.ttl.threadpool.TtlExecutors;
import java.util.Optional;

import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.task.AsyncListenableTaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.concurrent.ExecutorConfigurationSupport;
import org.springframework.util.Assert;
import org.springframework.util.concurrent.ListenableFuture;
import org.springframework.util.concurrent.ListenableFutureTask;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicLong;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
@Slf4j
@Getter
@NoArgsConstructor
public class WindyThreadPool extends ExecutorConfigurationSupport implements
    AsyncListenableTaskExecutor {

  public static final int MAX_SHOW_SPEND_TIME = 20000;
  private Integer corePoolSize = 10;
  private Integer maxPoolSize = 20;
  private Long timeout = 60L;
  private Integer queueSize = 100;
  private boolean allowCoreThreadTimeOut;
  private final Map<String, Long> timeCache = new ConcurrentHashMap(128);
  private ThreadPoolExecutor executor;

  /**
   * 提交了但没能执行的任务数：要么被 reject 抛了异常，要么被 Discard 类策略静默丢掉。
   * 这类任务在日志里只有一行 warn，事后翻日志才能发现，必须有计数器暴露给监控
   */
  private final AtomicLong rejectedTaskCounter = new AtomicLong();

  /**
   * 单次执行超过 {@link #MAX_SHOW_SPEND_TIME} 的任务数
   */
  private final AtomicLong slowTaskCounter = new AtomicLong();

  public ThreadPoolExecutor getThreadPoolExecutor() throws IllegalStateException {
    Assert.state(Objects.nonNull(executor), "ThreadPoolTaskExecutor not initialized");
    return executor;
  }

  public void execute(Runnable task) {
    Executor executor = this.getThreadPoolExecutor();

    try {
      TtlExecutors.getTtlExecutor(executor).execute(WrapperRunnable.wrapper(task));
    } catch (RejectedExecutionException rejectedExecutionException) {
      rejectedTaskCounter.incrementAndGet();
      log.warn("pool rejected task prefix={} poolSize={} activeCount={} queueSize={}",
          getThreadNamePrefix(), getThreadPoolExecutor().getPoolSize(),
          getThreadPoolExecutor().getActiveCount(), getThreadPoolExecutor().getQueue().size());
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public void execute(Runnable task, long startTimeout) {
    this.execute(task);
  }

  public Future<?> submit(Runnable task) {
    ExecutorService executor = this.getThreadPoolExecutor();
    try {
      return TtlExecutors.getTtlExecutorService(executor).submit(WrapperRunnable.wrapper(task));
    } catch (RejectedExecutionException rejectedExecutionException) {
      rejectedTaskCounter.incrementAndGet();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public <T> Future<T> submit(Callable<T> task) {
    ExecutorService executor = this.getThreadPoolExecutor();
    try {
      return TtlExecutors.getTtlExecutorService(executor).submit(WrapperRunnable.wrapperCall(task));
    } catch (RejectedExecutionException rejectedExecutionException) {
      rejectedTaskCounter.incrementAndGet();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public ListenableFuture<?> submitListenable(Runnable task) {
    ExecutorService executor = this.getThreadPoolExecutor();

    try {
      ListenableFutureTask<Object> future = new ListenableFutureTask(task, (Object) null);
      executor.execute(future);
      return future;
    } catch (RejectedExecutionException rejectedExecutionException) {
      rejectedTaskCounter.incrementAndGet();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public <T> ListenableFuture<T> submitListenable(Callable<T> task) {
    ExecutorService executor = this.getThreadPoolExecutor();
    try {
      ListenableFutureTask<T> future = new ListenableFutureTask(task);
      executor.execute(future);
      return future;
    } catch (RejectedExecutionException rejectedExecutionException) {
      rejectedTaskCounter.incrementAndGet();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  @Override
  protected ExecutorService initializeExecutor(ThreadFactory threadFactory, RejectedExecutionHandler rejectedHandler) {
    BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>(queueSize);
    ThreadPoolExecutor executor = new ThreadPoolExecutor(corePoolSize, maxPoolSize, timeout,
        TimeUnit.SECONDS, queue, threadFactory, rejectedHandler) {
      protected void beforeExecute(Thread t, Runnable r) {
        timeCache.put(String.valueOf(r.hashCode()), System.currentTimeMillis());
        super.beforeExecute(t, r);
      }

      @Override
      protected void afterExecute(Runnable r, Throwable throwable) {
        Long startTime = timeCache.remove(String.valueOf(r.hashCode()));
        //直接交给线程池执行的任务不一定经过 beforeExecute，取不到开始时间是正常情况
        if (Objects.nonNull(startTime)) {
          long duration = System.currentTimeMillis() - startTime;
          if (duration > MAX_SHOW_SPEND_TIME) {
            slowTaskCounter.incrementAndGet();
            logSlowTask(duration);
          }
        }
        if (Objects.nonNull(throwable)) {
          WindyThreadPool.log.error("pool task error prefix={}", getThreadNamePrefix(), throwable);
        }
      }
    };
    if (this.allowCoreThreadTimeOut) {
      executor.allowCoreThreadTimeOut(true);
    }

    this.executor = executor;
    return executor;
  }

  /**
   * 多个池共用这一套实现，长任务日志必须带池标识，否则无法定位是哪个池在堆积
   */
  private void logSlowTask(long duration) {
    ThreadPoolExecutor poolExecutor = getThreadPoolExecutor();
    WindyThreadPool.log.info(
        "slow task prefix={} duration={} activeCount={} completed={} taskCount={} queue={} "
            + "poolSize={} largestPoolSize={}",
        getThreadNamePrefix(), duration, poolExecutor.getActiveCount(),
        poolExecutor.getCompletedTaskCount(), poolExecutor.getTaskCount(),
        poolExecutor.getQueue().size(), poolExecutor.getPoolSize(),
        poolExecutor.getLargestPoolSize());
  }

  public long getCompletedTaskCount() {
    return Optional.ofNullable(executor).map(ThreadPoolExecutor::getCompletedTaskCount).orElse(0L);
  }

  public long getTaskCount() {
    return Optional.ofNullable(executor).map(ThreadPoolExecutor::getTaskCount).orElse(0L);
  }

  public int getQueueSize() {
    return Optional.ofNullable(executor).map(e -> e.getQueue().size()).orElse(0);
  }

  public int getActiveCount() {
    return Optional.ofNullable(executor).map(ThreadPoolExecutor::getActiveCount).orElse(0);
  }

  public long getRejectedCount() {
    return rejectedTaskCounter.get();
  }

  public long getSlowTaskCount() {
    return slowTaskCounter.get();
  }

  /**
   * Discard 类拒绝策略不会抛异常，任务被静默丢掉；由策略实现主动上报，否则这类池的
   * 丢弃在监控上永远是 0
   */
  public void markTaskDiscarded() {
    rejectedTaskCounter.incrementAndGet();
  }

  public void setCorePoolSize(Integer corePoolSize) {
    this.corePoolSize = corePoolSize;
  }

  public void setMaxPoolSize(Integer maxPoolSize) {
    this.maxPoolSize = maxPoolSize;
  }

  public void setTimeout(Long timeout) {
    this.timeout = timeout;
  }


  public void setQueueSize(Integer queueSize) {
    this.queueSize = queueSize;
  }

  public void setAllowCoreThreadTimeOut(boolean allowCoreThreadTimeOut) {
    this.allowCoreThreadTimeOut = allowCoreThreadTimeOut;
  }
}
