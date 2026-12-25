package com.zj.common.concurrent;

import com.zj.common.digest.DigestExecutors;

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

  /**
   * 近 5 分钟滚动统计窗口：采样只回答"此刻"，窗口才能回答"最近有没有堆积、拒绝、长尾"
   */
  private static final int METRIC_WINDOW_SECONDS = 300;

  private Integer corePoolSize = 10;
  private Integer maxPoolSize = 20;
  private Long timeout = 60L;
  private Integer queueSize = 100;
  private boolean allowCoreThreadTimeOut;

  /**
   * 慢任务判定阈值（毫秒），默认沿用 20 秒；不同池的任务时长差异很大，可按池调整
   */
  private Long slowTaskThresholdMillis = (long) MAX_SHOW_SPEND_TIME;
  private ThreadPoolExecutor executor;

  /**
   * 排队等待时长窗口：任务从提交到真正开始执行的毫秒数
   */
  private final RecentWindow waitWindow = new RecentWindow(METRIC_WINDOW_SECONDS);

  /**
   * 完成数窗口：用于折算近 5 分钟吞吐
   */
  private final RecentWindow completedWindow = new RecentWindow(METRIC_WINDOW_SECONDS);

  /**
   * 被拒绝/丢弃任务数窗口
   */
  private final RecentWindow rejectedWindow = new RecentWindow(METRIC_WINDOW_SECONDS);

  /**
   * 慢任务数窗口
   */
  private final RecentWindow slowWindow = new RecentWindow(METRIC_WINDOW_SECONDS);

  /**
   * 提交了但没能执行的任务数：要么被 reject 抛了异常，要么被 Discard 类策略静默丢掉。
   * 这类任务在日志里只有一行 warn，事后翻日志才能发现，必须有计数器暴露给监控
   */
  private final AtomicLong rejectedTaskCounter = new AtomicLong();

  /**
   * 单次执行超过 {@link #slowTaskThresholdMillis} 的任务数
   */
  private final AtomicLong slowTaskCounter = new AtomicLong();

  /**
   * 暴露底层池仅供监控采样读取指标；业务提交必须走 execute/submit，
   * 直接向底层池提交的任务不会被包装 MDC 上下文
   */
  public ThreadPoolExecutor getThreadPoolExecutor() throws IllegalStateException {
    Assert.state(Objects.nonNull(executor), "ThreadPoolTaskExecutor not initialized");
    return executor;
  }

  public void execute(Runnable task) {
    Executor executor = this.getThreadPoolExecutor();

    try {
      executor.execute(DigestExecutors.wrap(track(task)));
    } catch (RejectedExecutionException rejectedExecutionException) {
      recordRejected();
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
      return executor.submit(DigestExecutors.wrap(track(task)));
    } catch (RejectedExecutionException rejectedExecutionException) {
      recordRejected();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public <T> Future<T> submit(Callable<T> task) {
    ExecutorService executor = this.getThreadPoolExecutor();
    try {
      return executor.submit(DigestExecutors.wrap(track(task)));
    } catch (RejectedExecutionException rejectedExecutionException) {
      recordRejected();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public ListenableFuture<?> submitListenable(Runnable task) {
    ExecutorService executor = this.getThreadPoolExecutor();

    try {
      ListenableFutureTask<Object> future = new ListenableFutureTask(DigestExecutors.wrap(track(task)), (Object) null);
      executor.execute(future);
      return future;
    } catch (RejectedExecutionException rejectedExecutionException) {
      recordRejected();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  public <T> ListenableFuture<T> submitListenable(Callable<T> task) {
    ExecutorService executor = this.getThreadPoolExecutor();
    try {
      ListenableFutureTask<T> future = new ListenableFutureTask(DigestExecutors.wrap(track(task)));
      executor.execute(future);
      return future;
    } catch (RejectedExecutionException rejectedExecutionException) {
      recordRejected();
      throw new TaskRejectedException("Executor [" + executor + "] did not accept task: " + task,
          rejectedExecutionException);
    }
  }

  @Override
  protected ExecutorService initializeExecutor(ThreadFactory threadFactory, RejectedExecutionHandler rejectedHandler) {
    BlockingQueue<Runnable> queue = new LinkedBlockingQueue<>(queueSize);
    ThreadPoolExecutor executor = new ThreadPoolExecutor(corePoolSize, maxPoolSize, timeout,
        TimeUnit.SECONDS, queue, threadFactory, rejectedHandler) {
      @Override
      protected void afterExecute(Runnable r, Throwable throwable) {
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
   * 任务包装：在提交时记下入队时刻，执行开始时算出排队等待时长，结束时记完成数并判断是否慢任务。
   * 用包装对象计时而不是 beforeExecute/afterExecute + hashCode 缓存：后者在任务被 CallerRuns
   * 回退到提交线程时取不到开始时间，也会因 hashCode 碰撞互相覆盖
   */
  private Runnable track(Runnable delegate) {
    if (Objects.isNull(delegate)) {
      return null;
    }
    return new TrackedRunnable(delegate);
  }

  private <T> Callable<T> track(Callable<T> delegate) {
    if (Objects.isNull(delegate)) {
      return null;
    }
    return new TrackedCallable<>(delegate);
  }

  private void recordRejected() {
    rejectedTaskCounter.incrementAndGet();
    rejectedWindow.record();
  }

  private void recordCompleted(long startNanos) {
    long durationMs = (System.nanoTime() - startNanos) / 1_000_000L;
    completedWindow.record();
    if (durationMs > slowTaskThresholdMillis) {
      slowWindow.record();
      slowTaskCounter.incrementAndGet();
      logSlowTask(durationMs);
    }
  }

  private final class TrackedRunnable implements Runnable {

    private final Runnable delegate;
    private final long enqueueNanos = System.nanoTime();

    private TrackedRunnable(Runnable delegate) {
      this.delegate = delegate;
    }

    @Override
    public void run() {
      waitWindow.record((System.nanoTime() - enqueueNanos) / 1_000_000L);
      long startNanos = System.nanoTime();
      try {
        delegate.run();
      } finally {
        recordCompleted(startNanos);
      }
    }
  }

  private final class TrackedCallable<T> implements Callable<T> {

    private final Callable<T> delegate;
    private final long enqueueNanos = System.nanoTime();

    private TrackedCallable(Callable<T> delegate) {
      this.delegate = delegate;
    }

    @Override
    public T call() throws Exception {
      waitWindow.record((System.nanoTime() - enqueueNanos) / 1_000_000L);
      long startNanos = System.nanoTime();
      try {
        return delegate.call();
      } finally {
        recordCompleted(startNanos);
      }
    }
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

  public RecentWindow.Snapshot getWaitSnapshot() {
    return waitWindow.snapshot();
  }

  public RecentWindow.Snapshot getCompletedSnapshot() {
    return completedWindow.snapshot();
  }

  public RecentWindow.Snapshot getRejectedSnapshot() {
    return rejectedWindow.snapshot();
  }

  public RecentWindow.Snapshot getSlowSnapshot() {
    return slowWindow.snapshot();
  }

  /**
   * 近 5 分钟排队等待时长均值（毫秒），窗口内没有任务时为 0
   */
  public long getWaitMsAvg() {
    RecentWindow.Snapshot snapshot = waitWindow.snapshot();
    return snapshot.getCount() == 0 ? 0L : snapshot.getSum() / snapshot.getCount();
  }

  /**
   * 近 5 分钟排队等待时长峰值（毫秒）
   */
  public long getWaitMsMax() {
    return waitWindow.snapshot().getMax();
  }

  /**
   * 近 5 分钟被拒绝/丢弃的任务数
   */
  public long getRecentRejectedCount() {
    return rejectedWindow.count();
  }

  /**
   * 近 5 分钟完成的任务数
   */
  public long getRecentCompletedCount() {
    return completedWindow.count();
  }

  /**
   * 近 5 分钟完成吞吐，折算为每分钟任务数
   */
  public long getRecentCompletedPerMin() {
    return Math.round(completedWindow.toPerMinute(completedWindow.count()));
  }

  /**
   * 近 5 分钟慢任务数
   */
  public long getRecentSlowCount() {
    return slowWindow.count();
  }

  /**
   * Discard 类拒绝策略不会抛异常，任务被静默丢掉；由策略实现主动上报，否则这类池的
   * 丢弃在监控上永远是 0
   */
  public void markTaskDiscarded() {
    recordRejected();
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

  public void setSlowTaskThresholdMillis(Long slowTaskThresholdMillis) {
    this.slowTaskThresholdMillis = Objects.isNull(slowTaskThresholdMillis)
        ? (long) MAX_SHOW_SPEND_TIME : slowTaskThresholdMillis;
  }
}
