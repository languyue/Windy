package com.zj.metrics.calculate.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricResultBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.entity.enums.DimensionType;
import com.zj.domain.repository.demand.IBugQueryRepository;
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
 * 系统健康度指标测试：锁定需求完成率、缺陷修复率、需求逾期率计算及健康度加权公式，
 * 需求为空时不继续查询缺陷。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class SystemHealthyMetricTest {

  private static final long DAY_MS = 24 * 60 * 60 * 1000L;

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IMetricResultCommandRepository metricResultRepository;

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private IBugQueryRepository bugRepository;

  private SystemHealthyMetric metric;

  @BeforeEach
  void setUp() {
    metric = new SystemHealthyMetric(uniqueIdService, metricResultRepository, demandRepository,
        bugRepository);
  }

  @Test
  void metricTypeAndMatchShouldFollowSystemHealthRule() {
    assertEquals("system_health", metric.getMetricType());
    assertTrue(metric.matchMetric("system", "health"));
    assertFalse(metric.matchMetric("system", "delay"));
    assertFalse(metric.matchMetric("demand", "health"));
    assertFalse(metric.matchMetric(null, null));
  }

  @Test
  void calculateMetricShouldReturnZeroWhenNoDemands() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());

    assertEquals(0, metric.calculateMetric(definition(), Collections.emptyList()));

    verifyNoInteractions(bugRepository, uniqueIdService, metricResultRepository);
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldComputeAllPercentsAndHealthScore() {
    long now = System.currentTimeMillis();
    List<DemandBO> demands = Arrays.asList(
        demand(DemandStatus.ACCEPT_PASSED, now - DAY_MS),
        demand(DemandStatus.ACCEPT_PASSED, now + DAY_MS),
        demand(DemandStatus.WORKING, now - DAY_MS),
        demand(DemandStatus.NOT_HANDLE, now + DAY_MS));
    List<BugBO> bugs = Arrays.asList(bug(BugStatus.PUBLISHED), bug(BugStatus.WORKING));
    when(demandRepository.getAllDemands()).thenReturn(demands);
    when(bugRepository.getAllBugs()).thenReturn(bugs);
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(4, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(4, results.size());
    assertEquals(50.0, results.get(MetricNameType.DEMAND_COMPLETE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(50.0, results.get(MetricNameType.BUG_COMPLETE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(25.0, results.get(MetricNameType.DEMAND_OVERDUE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(57.5, results.get(MetricNameType.SYSTEM_HEALTH.getMetricName()).getValue(), 1e-6);
    results.values().forEach(result -> {
      assertEquals("def-1", result.getMetricId());
      assertEquals("system_health", result.getTag());
      assertEquals(DimensionType.STATISTICS.getType(), result.getDimension());
    });
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldRoundPercentToOneDecimalBeforeHealthFormula() {
    long now = System.currentTimeMillis();
    List<DemandBO> demands = Arrays.asList(
        demand(DemandStatus.ACCEPT_PASSED, now - DAY_MS),
        demand(DemandStatus.WORKING, now - DAY_MS),
        demand(DemandStatus.WORKING, now + DAY_MS));
    List<BugBO> bugs = Arrays.asList(bug(BugStatus.PUBLISHED), bug(BugStatus.WORKING));
    when(demandRepository.getAllDemands()).thenReturn(demands);
    when(bugRepository.getAllBugs()).thenReturn(bugs);
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(4, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(33.3, results.get(MetricNameType.DEMAND_COMPLETE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(33.3, results.get(MetricNameType.DEMAND_OVERDUE_PERCENT.getMetricName()).getValue(), 0.0);
    // 0.4*33.3 + 0.3*50.0 + 0.3*(100-33.3) = 48.33
    assertEquals(48.33, results.get(MetricNameType.SYSTEM_HEALTH.getMetricName()).getValue(), 1e-6);
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldReturnZeroScoreWhenAllDemandsOverdueAndBugsIncomplete() {
    long now = System.currentTimeMillis();
    when(demandRepository.getAllDemands())
        .thenReturn(Collections.singletonList(demand(DemandStatus.WORKING, now - DAY_MS)));
    when(bugRepository.getAllBugs()).thenReturn(Collections.singletonList(bug(BugStatus.WORKING)));
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    assertEquals(4, metric.calculateMetric(definition(), Collections.emptyList()));

    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(0.0, results.get(MetricNameType.DEMAND_COMPLETE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(0.0, results.get(MetricNameType.BUG_COMPLETE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(100.0, results.get(MetricNameType.DEMAND_OVERDUE_PERCENT.getMetricName()).getValue(), 0.0);
    assertEquals(0.0, results.get(MetricNameType.SYSTEM_HEALTH.getMetricName()).getValue(), 1e-6);
  }

  private Map<String, MetricResultBO> captureSavedByName() {
    ArgumentCaptor<List<MetricResultBO>> captor = ArgumentCaptor.forClass(List.class);
    verify(metricResultRepository).batchSaveResult(captor.capture());
    return captor.getValue().stream()
        .collect(Collectors.toMap(MetricResultBO::getResultName, Function.identity()));
  }

  private DemandBO demand(DemandStatus status, long expectTime) {
    DemandBO demand = new DemandBO();
    demand.setStatus(status.getType());
    demand.setExpectTime(expectTime);
    return demand;
  }

  private BugBO bug(BugStatus status) {
    BugBO bug = new BugBO();
    bug.setStatus(status.getType());
    return bug;
  }

  private MetricDefinitionBO definition() {
    MetricDefinitionBO definition = new MetricDefinitionBO();
    definition.setMetricId("def-1");
    return definition;
  }
}
