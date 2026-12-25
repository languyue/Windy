package com.zj.metrics.calculate.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricResultBO;
import com.zj.domain.entity.bo.metric.MetricSourceBO;
import com.zj.domain.entity.enums.DimensionType;
import com.zj.domain.repository.metric.IMetricResultCommandRepository;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 指标计算基类测试：锁定生成指标结果时使用指标定义ID（覆盖临时生成ID）、统计维度及结果类型透传。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class BaseMetricTest {

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IMetricResultCommandRepository metricResultRepository;

  private TestMetric metric;

  @BeforeEach
  void setUp() {
    metric = new TestMetric(uniqueIdService, metricResultRepository);
  }

  @Test
  void createMetricResultShouldOverrideGeneratedIdWithMetricDefinitionId() {
    when(uniqueIdService.getUniqueId()).thenReturn("generated-id");

    MetricResultBO result = metric.createMetricResult("需求完成率", "metric-1", "system_health", 3.5);

    assertEquals("metric-1", result.getMetricId());
    assertEquals(DimensionType.STATISTICS.getType(), result.getDimension());
    assertEquals(3.5, result.getValue(), 0.0);
    assertEquals("需求完成率", result.getResultName());
    assertEquals("system_health", result.getTag());
    assertNull(result.getResultType());
    assertNotNull(result.getCreateTime());
    verify(uniqueIdService).getUniqueId();
  }

  @Test
  void createMetricResultShouldKeepResultTypeWhenProvided() {
    when(uniqueIdService.getUniqueId()).thenReturn("generated-id");

    MetricResultBO result = metric.createMetricResult("需求完成率", "metric-1", "system_health", 3.5,
        "percent");

    assertEquals("metric-1", result.getMetricId());
    assertEquals("percent", result.getResultType());
  }

  @Test
  void batchSaveMetricShouldDelegateToRepository() {
    List<MetricResultBO> results = Collections.singletonList(new MetricResultBO());
    when(metricResultRepository.batchSaveResult(results)).thenReturn(true);

    assertTrue(metric.batchSaveMetric(results));

    verify(metricResultRepository).batchSaveResult(results);
  }

  private static class TestMetric extends BaseMetric {

    TestMetric(UniqueIdService uniqueIdService, IMetricResultCommandRepository metricResultRepository) {
      super(uniqueIdService, metricResultRepository);
    }

    @Override
    public String getMetricType() {
      return "test_metric";
    }

    @Override
    public boolean matchMetric(String category, String calcType) {
      return false;
    }

    @Override
    public Integer calculateMetric(MetricDefinitionBO metricDefinition,
        List<MetricSourceBO> metricSources) {
      return 0;
    }
  }
}
