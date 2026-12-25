package com.zj.contract.interaction.metric;

import lombok.Data;

/**
 * 研发效能异常指标预警阈值。
 *
 * <p>字段初始值即默认预警口径，系统未配置或字段缺省时按默认值判定。</p>
 *
 * @author guyuelan
 */
@Data
public class MetricThresholdView {

  /**
   * 前置时间 Lead Time 上限（天）
   */
  private Double leadTimeMax = 9d;

  /**
   * 交付周期 Cycle Time 上限（天）
   */
  private Double cycleTimeMax = 5d;

  /**
   * 部署频率下限（次/周）
   */
  private Double deployFrequencyMin = 6d;

  /**
   * 变更失败率上限（%）
   */
  private Double changeFailureRateMax = 12d;

  /**
   * 平均恢复时间 MTTR 上限（小时）
   */
  private Double mttrMax = 4d;
}
