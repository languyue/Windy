package com.zj.pipeline.adapter;

import com.zj.contract.interaction.metric.IMetricThresholdReader;
import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import org.springframework.stereotype.Service;

/**
 * 效能异常指标预警阈值只读端口的实现。
 *
 * <p>阈值持久化在流水线域的系统配置表 system_config 中，
 * 效能指标域通过本适配器读取，避免跨域直接依赖仓储。</p>
 *
 * @author guyuelan
 */
@Service
public class MetricThresholdReader implements IMetricThresholdReader {

  private final ISystemConfigQueryRepository systemConfigRepository;

  public MetricThresholdReader(ISystemConfigQueryRepository systemConfigRepository) {
    this.systemConfigRepository = systemConfigRepository;
  }

  @Override
  public MetricThresholdView getMetricThreshold() {
    return systemConfigRepository.getMetricThreshold();
  }
}
