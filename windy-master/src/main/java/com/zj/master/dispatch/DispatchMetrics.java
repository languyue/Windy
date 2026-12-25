package com.zj.master.dispatch;

import com.zj.common.concurrent.RecentWindow;
import org.springframework.stereotype.Component;

/**
 * master 下发链路的 5 分钟滚动窗口指标：下发次数、失败次数与平均耗时。
 *
 * <p>下发失败会立即抛出或返回 false，但瞬时池指标上看不出来：失败率与耗时才是判断
 * "master 是否被下发链路拖住"的直接依据。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Component
public class DispatchMetrics {

  private final RecentWindow attemptWindow = new RecentWindow();
  private final RecentWindow failureWindow = new RecentWindow();
  private final RecentWindow latencyWindow = new RecentWindow();

  /**
   * 记录一次下发尝试（无论成功失败）
   */
  public void recordAttempt() {
    attemptWindow.record();
  }

  /**
   * 记录一次成功下发及其耗时（毫秒）
   */
  public void recordSuccess(long elapsedMs) {
    latencyWindow.record(Math.max(0L, elapsedMs));
  }

  /**
   * 记录一次下发失败
   */
  public void recordFailure() {
    failureWindow.record();
  }

  /**
   * 近 5 分钟下发尝试次数
   */
  public long getRecentAttempts() {
    return attemptWindow.count();
  }

  /**
   * 近 5 分钟下发失败次数
   */
  public long getRecentFailures() {
    return failureWindow.count();
  }

  /**
   * 近 5 分钟成功下发的平均耗时（毫秒），窗口内没有成功记录时为 0
   */
  public long getRecentAvgLatencyMs() {
    RecentWindow.Snapshot snapshot = latencyWindow.snapshot();
    return snapshot.getCount() == 0 ? 0L : snapshot.getSum() / snapshot.getCount();
  }
}
