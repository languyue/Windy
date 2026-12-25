package com.zj.metrics.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * 指标工具测试：锁定数值统一保留一位小数且采用四舍五入。
 *
 * @author guyuelan
 */
public class MetricUtilsTest {

  @Test
  void scaleTo1DecimalShouldRoundHalfUp() {
    assertEquals(1.3, MetricUtils.scaleTo1Decimal(1.26), 0.0);
    assertEquals(1.2, MetricUtils.scaleTo1Decimal(1.24), 0.0);
    assertEquals(2.3, MetricUtils.scaleTo1Decimal(2.25), 0.0);
  }

  @Test
  void scaleTo1DecimalShouldKeepIntegerAsOneDecimal() {
    assertEquals(3.0, MetricUtils.scaleTo1Decimal(3d), 0.0);
    assertEquals(0.0, MetricUtils.scaleTo1Decimal(0d), 0.0);
  }

  @Test
  void scaleTo1DecimalShouldRoundRepeatingDecimal() {
    assertEquals(66.7, MetricUtils.scaleTo1Decimal(2 * 100d / 3), 0.0);
  }
}
