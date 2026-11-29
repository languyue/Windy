package com.zj.common.adapter.monitor;

import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 就绪判断必须按"注册表里有没有对端实例"这个事实走，而不是启动后固定等待。
 *
 * @author guyuelan
 */
public class InstanceMonitorTest {

  @Test
  void shouldBecomeStableOnceInstanceIsFound() {
    AtomicInteger queryCount = new AtomicInteger();
    InstanceMonitor monitor = new InstanceMonitor(serviceId -> queryCount.incrementAndGet() > 1);

    assertTrue(monitor.isUnStable("WindyMaster"), "注册表为空时应视为不稳定");
    assertFalse(monitor.isUnStable("WindyMaster"), "看到实例后立即稳定");
    assertFalse(monitor.isUnStable("WindyMaster"), "稳定后不再查询注册表");
    assertEquals(2, queryCount.get(), "稳定后不应重复访问发现客户端");
  }

  @Test
  void servicesShouldBeJudgedIndependently() {
    InstanceMonitor monitor = new InstanceMonitor("WindyMaster"::equals);

    assertFalse(monitor.isUnStable("WindyMaster"));
    assertTrue(monitor.isUnStable("WindyClient"), "另一个服务未就绪时不能被前一个带过");
  }
}
