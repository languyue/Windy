package com.zj.common.concurrent;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 时间轮调度回归：到期触发、跨圈、同 id 覆盖与按组取消
 */
public class TimeWheelTest {

  private TimeWheel<String> wheel;

  @AfterEach
  void tearDown() {
    if (wheel != null) {
      wheel.close();
    }
  }

  @Test
  void taskShouldFireAfterDelay() throws Exception {
    CountDownLatch latch = new CountDownLatch(1);
    wheel = new TimeWheel<>(20, 8, task -> {
      if ("t1".equals(task.getPayload())) {
        latch.countDown();
      }
    });
    wheel.start();
    wheel.schedule("t1", "g1", 80, "t1");
    assertTrue(latch.await(2, TimeUnit.SECONDS));
    assertEquals(0, wheel.pendingSize());
  }

  @Test
  void delayLongerThanWheelShouldFireExactlyOnceAtFireTick() throws Exception {
    AtomicInteger fired = new AtomicInteger();
    CountDownLatch latch = new CountDownLatch(1);
    wheel = new TimeWheel<>(20, 8, task -> {
      fired.incrementAndGet();
      latch.countDown();
    });
    wheel.start();
    // 覆盖一整圈（8 * 20ms = 160ms）之后再到期，验证按圈轮转不会提前触发
    wheel.schedule("t1", "g1", 260, "t1");
    assertTrue(latch.await(2, TimeUnit.SECONDS));
    Thread.sleep(200);
    assertEquals(1, fired.get());
  }

  @Test
  void scheduleSameTaskIdShouldReplacePrevious() throws Exception {
    List<String> fired = new CopyOnWriteArrayList<>();
    CountDownLatch latch = new CountDownLatch(1);
    wheel = new TimeWheel<>(20, 8, task -> {
      fired.add(task.getPayload());
      latch.countDown();
    });
    wheel.start();
    wheel.schedule("t1", "g1", 40, "old");
    wheel.schedule("t1", "g1", 120, "new");
    assertTrue(latch.await(2, TimeUnit.SECONDS));
    Thread.sleep(150);
    assertEquals(1, fired.size());
    assertEquals("new", fired.get(0));
  }

  @Test
  void cancelGroupShouldStopAndReturnTasks() throws Exception {
    List<String> fired = new CopyOnWriteArrayList<>();
    wheel = new TimeWheel<>(20, 8, task -> fired.add(task.getPayload()));
    wheel.start();
    wheel.schedule("t1", "pipeline-1", 120, "n1");
    wheel.schedule("t2", "pipeline-1", 120, "n2");
    wheel.schedule("t3", "pipeline-2", 120, "n3");

    List<TimeWheel.ScheduledTask<String>> cancelled = wheel.cancelGroup("pipeline-1");
    assertEquals(2, cancelled.size());
    assertEquals(1, wheel.pendingSize());

    Thread.sleep(250);
    assertEquals(1, fired.size());
    assertEquals("n3", fired.get(0));
  }

  @Test
  void cancelSingleTaskShouldReturnFalseWhenAbsent() {
    wheel = new TimeWheel<>(20, 8, task -> {
    });
    wheel.start();
    wheel.schedule("t1", "g1", 60, "t1");
    assertTrue(wheel.cancel("t1"));
    assertFalse(wheel.cancel("t1"));
    assertEquals(0, wheel.pendingSize());
  }
}
