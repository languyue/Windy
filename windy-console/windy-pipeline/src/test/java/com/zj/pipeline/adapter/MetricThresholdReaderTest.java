package com.zj.pipeline.adapter;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import org.junit.jupiter.api.Test;

/**
 * 效能预警阈值只读端口委托回归。
 *
 * @author guyuelan
 */
public class MetricThresholdReaderTest {

  @Test
  void getMetricThresholdShouldDelegateToSystemConfigRepository() {
    ISystemConfigQueryRepository repository = mock(ISystemConfigQueryRepository.class);
    MetricThresholdView view = new MetricThresholdView();
    when(repository.getMetricThreshold()).thenReturn(view);
    MetricThresholdReader reader = new MetricThresholdReader(repository);

    assertSame(view, reader.getMetricThreshold());
    verify(repository).getMetricThreshold();
  }
}
