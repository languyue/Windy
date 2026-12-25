package com.zj.metrics.calculate.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricResultBO;
import com.zj.domain.entity.enums.DimensionType;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.domain.repository.metric.IMetricResultCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 需求延期指标测试：锁定固定产出需求工时与需求搁置时长两条结果，
 * 工时按自然日累计并保留一位小数，开始时间缺失时以当前时间作为研发开始时间。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class DemandDelayMetricTest {

  private static final long DAY_MS = 24 * 60 * 60 * 1000L;

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IMetricResultCommandRepository metricResultRepository;

  private DemandDelayMetric metric;

  @BeforeEach
  void setUp() {
    metric = new DemandDelayMetric(demandRepository, uniqueIdService, metricResultRepository);
  }

  @Test
  void metricTypeAndMatchShouldFollowDemandDelayRule() {
    assertEquals("demand_delay", metric.getMetricType());
    assertTrue(metric.matchMetric("demand", "delay"));
    assertFalse(metric.matchMetric("demand", "status"));
    assertFalse(metric.matchMetric("bug", "delay"));
    assertFalse(metric.matchMetric(null, null));
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldSaveZeroResultsWhenNoNotCompleteDemands() {
    when(demandRepository.getNotCompleteDemands()).thenReturn(Collections.emptyList());
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(2, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(2, results.size());
    assertEquals(0.0, results.get(MetricNameType.DEMAND_WORKLOAD.getMetricName()).getValue(), 0.0);
    assertEquals(0.0, results.get(MetricNameType.DEMAND_WAIT_TIME.getMetricName()).getValue(), 0.0);
    results.values().forEach(result -> {
      assertEquals("def-1", result.getMetricId());
      assertEquals("demand_delay", result.getTag());
      assertEquals(DimensionType.STATISTICS.getType(), result.getDimension());
      assertNotNull(result.getCreateTime());
    });
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldAccumulateWorkAndDelayDays() {
    long now = System.currentTimeMillis();
    DemandBO first = demand(now - 2 * DAY_MS, now - 2 * DAY_MS);
    DemandBO second = demand(now - 3 * DAY_MS, now - 3 * DAY_MS);
    DemandBO delayed = demand(now - 2 * DAY_MS, now - DAY_MS);
    when(demandRepository.getNotCompleteDemands()).thenReturn(Arrays.asList(first, delayed, second));
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(2, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(7.0, results.get(MetricNameType.DEMAND_WORKLOAD.getMetricName()).getValue(), 0.0);
    assertEquals(1.0, results.get(MetricNameType.DEMAND_WAIT_TIME.getMetricName()).getValue(), 0.0);
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldUseCurrentTimeWhenStartTimeMissing() {
    long now = System.currentTimeMillis();
    DemandBO demand = demand(now - 2 * DAY_MS, null);
    when(demandRepository.getNotCompleteDemands()).thenReturn(Collections.singletonList(demand));
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(2, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(2.0, results.get(MetricNameType.DEMAND_WORKLOAD.getMetricName()).getValue(), 0.0);
    assertEquals(2.0, results.get(MetricNameType.DEMAND_WAIT_TIME.getMetricName()).getValue(), 0.0);
  }

  private Map<String, MetricResultBO> captureSavedByName() {
    ArgumentCaptor<List<MetricResultBO>> captor = ArgumentCaptor.forClass(List.class);
    verify(metricResultRepository).batchSaveResult(captor.capture());
    return captor.getValue().stream()
        .collect(Collectors.toMap(MetricResultBO::getResultName, Function.identity()));
  }

  private DemandBO demand(long createTime, Long startTime) {
    DemandBO demand = new DemandBO();
    demand.setCreateTime(createTime);
    demand.setStartTime(startTime);
    return demand;
  }

  private MetricDefinitionBO definition() {
    MetricDefinitionBO definition = new MetricDefinitionBO();
    definition.setMetricId("def-1");
    return definition;
  }
}
