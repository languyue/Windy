package com.zj.common.concurrent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * 滚动窗口统计测试：分桶聚合、过期淘汰与每分钟速率折算。
 *
 * @author guyuelan
 */
public class RecentWindowTest {

  @Test
  void newWindowShouldStartEmpty() {
    RecentWindow window = new RecentWindow();

    assertEquals(300, RecentWindow.DEFAULT_WINDOW_SECONDS);
    RecentWindow.Snapshot snapshot = window.snapshot();
    assertEquals(0, snapshot.getCount());
    assertEquals(0, snapshot.getSum());
    assertEquals(0, snapshot.getMax());
    assertEquals(0, window.count());
  }

  @Test
  void recordShouldAggregateCountSumAndMax() {
    RecentWindow window = new RecentWindow(10);

    window.record(5);
    window.record(10);
    window.record();
    window.record();

    RecentWindow.Snapshot snapshot = window.snapshot();
    assertEquals(4, snapshot.getCount());
    assertEquals(17, snapshot.getSum());
    assertEquals(10, snapshot.getMax());
    assertEquals(4, window.count());
  }

  @Test
  void nonPositiveWindowSizeShouldFallbackToOneSecond() {
    RecentWindow window = new RecentWindow(0);

    window.record(3);
    window.record(8);

    RecentWindow.Snapshot snapshot = window.snapshot();
    assertEquals(2, snapshot.getCount());
    assertEquals(11, snapshot.getSum());
    assertEquals(8, snapshot.getMax());
  }

  @Test
  void toPerMinuteShouldUseSurvivalTimeWithinWindow() {
    // 窗口 1 秒时存活时长恒为 1000ms，折算结果稳定可断言
    RecentWindow window = new RecentWindow(1);

    assertEquals(0.0, window.toPerMinute(0), 0.0001);
    assertEquals(60.0, window.toPerMinute(1), 0.0001);
    assertEquals(120.0, window.toPerMinute(2), 0.0001);
  }

  @Test
  void perMinuteShouldBePositiveAfterRecord() {
    RecentWindow window = new RecentWindow(5);

    window.record();

    assertTrue(window.perMinute() > 0);
    assertTrue(window.perMinute() <= 60.0);
  }

  @Test
  void expiredBucketsShouldBeDroppedAndReused() throws Exception {
    RecentWindow window = new RecentWindow(1);
    window.record(7);
    window.record(9);
    assertEquals(2, window.snapshot().getCount());

    Thread.sleep(1100L);

    RecentWindow.Snapshot expired = window.snapshot();
    assertEquals(0, expired.getCount());
    assertEquals(0, expired.getSum());
    assertEquals(0, expired.getMax());

    window.record(4);

    RecentWindow.Snapshot reused = window.snapshot();
    assertEquals(1, reused.getCount());
    assertEquals(4, reused.getSum());
    assertEquals(4, reused.getMax());
  }
}
