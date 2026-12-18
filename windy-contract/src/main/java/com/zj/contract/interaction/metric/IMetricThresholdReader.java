package com.zj.contract.interaction.metric;

/**
 * 研发效能异常指标预警阈值只读查询端口。
 *
 * <p>由流水线域基于系统配置提供实现，效能指标域只依赖本接口读取当前生效的阈值，
 * 不直接依赖流水线域的系统配置仓储。</p>
 *
 * @author guyuelan
 */
public interface IMetricThresholdReader {

  /**
   * 获取当前生效的效能异常指标预警阈值
   *
   * @return 阈值配置，未配置时返回默认阈值
   */
  MetricThresholdView getMetricThreshold();
}
