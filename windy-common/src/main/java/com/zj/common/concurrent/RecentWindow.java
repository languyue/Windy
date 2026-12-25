package com.zj.common.concurrent;

/**
 * 固定时间跨度的滚动窗口统计：按秒分桶，记录次数、数值总和与峰值。
 *
 * <p>瞬时快照只能回答"此刻"，而拒绝、尖峰、长尾这些真正决定扩容结论的事件在两次采样之间
 * 就会消失。这里用环形分桶把最近 N 秒的数据保留下来，采样时直接读窗口，不再依赖
 * "两次采样之间有没有刚好撞上尖峰"。</p>
 *
 * <p>所有桶共用同一把锁：单次记录只做常数级数组操作，临界区很短；窗口按秒对齐，
 * 过期桶在新数据写入时被自然覆盖，不需要额外的清理线程。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
public class RecentWindow {

  /**
   * 默认窗口长度：5 分钟。足够覆盖一次发布或一轮构建的抖动，又不会把很早的峰值带进来
   */
  public static final int DEFAULT_WINDOW_SECONDS = 300;

  private final int windowSeconds;
  private final long[] bucketSeconds;
  private final long[] bucketCounts;
  private final long[] bucketSums;
  private final long[] bucketMax;
  private final long createdEpochMs;

  public RecentWindow() {
    this(DEFAULT_WINDOW_SECONDS);
  }

  public RecentWindow(int windowSeconds) {
    this.windowSeconds = Math.max(1, windowSeconds);
    this.bucketSeconds = new long[this.windowSeconds];
    this.bucketCounts = new long[this.windowSeconds];
    this.bucketSums = new long[this.windowSeconds];
    this.bucketMax = new long[this.windowSeconds];
    this.createdEpochMs = System.currentTimeMillis();
  }

  /**
   * 记录一个数值：既计入次数，也计入总和与峰值
   */
  public synchronized void record(long value) {
    long nowSec = System.currentTimeMillis() / 1000L;
    int index = (int) Math.floorMod(nowSec, (long) windowSeconds);
    if (bucketSeconds[index] != nowSec) {
      bucketSeconds[index] = nowSec;
      bucketCounts[index] = 0;
      bucketSums[index] = 0;
      bucketMax[index] = 0;
    }
    bucketCounts[index]++;
    bucketSums[index] += value;
    if (value > bucketMax[index]) {
      bucketMax[index] = value;
    }
  }

  /**
   * 记录一次事件，等价于 {@code record(1)}
   */
  public void record() {
    record(1L);
  }

  /**
   * 当前窗口内有效桶的聚合结果
   */
  public synchronized Snapshot snapshot() {
    long nowSec = System.currentTimeMillis() / 1000L;
    long minSec = nowSec - windowSeconds + 1;
    long count = 0;
    long sum = 0;
    long max = 0;
    for (int i = 0; i < windowSeconds; i++) {
      long stamp = bucketSeconds[i];
      if (stamp < minSec || stamp > nowSec) {
        continue;
      }
      count += bucketCounts[i];
      sum += bucketSums[i];
      if (bucketMax[i] > max) {
        max = bucketMax[i];
      }
    }
    return new Snapshot(count, sum, max);
  }

  /**
   * 窗口内的事件次数
   */
  public long count() {
    return snapshot().getCount();
  }

  /**
   * 把窗口内次数折算成"每分钟多少次"。进程刚启动不足 5 分钟时按实际存活时长折算，
   * 否则会把早高峰的吞吐低估成一个极小值
   */
  public double perMinute() {
    return toPerMinute(snapshot().getCount());
  }

  /**
   * 按窗口存活时长折算每分钟速率
   */
  public double toPerMinute(long count) {
    long elapsedMs = Math.max(1000L,
        Math.min(System.currentTimeMillis() - createdEpochMs, windowSeconds * 1000L));
    return count * 60000.0 / elapsedMs;
  }

  /**
   * 窗口聚合快照：次数、总和与峰值
   */
  public static class Snapshot {

    private final long count;
    private final long sum;
    private final long max;

    public Snapshot(long count, long sum, long max) {
      this.count = count;
      this.sum = sum;
      this.max = max;
    }

    public long getCount() {
      return count;
    }

    public long getSum() {
      return sum;
    }

    public long getMax() {
      return max;
    }
  }
}
