package com.zj.metrics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.metric.IMetricPipelineReader;
import com.zj.contract.interaction.metric.IMetricThresholdReader;
import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.repository.demand.IBugQueryRepository;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.metrics.entity.dashboard.MetricDeliveryDto;
import com.zj.metrics.entity.dashboard.MetricEfficiencyDto;
import com.zj.metrics.entity.dashboard.MetricOverviewDto;
import com.zj.metrics.entity.dashboard.MetricQualityDto;
import com.zj.metrics.entity.dashboard.MetricRisksDto;
import com.zj.metrics.entity.dashboard.MetricStabilityDto;
import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 驾驶舱看板服务测试：锁定无数据时各看板返回零值结构、天数参数归一化、
 * 外部读取异常时回退默认阈值/空数据，以及风险列表忽略终态需求与缺陷。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class DashboardServiceTest {

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private IBugQueryRepository bugRepository;

  @Mock
  private IMetricThresholdReader thresholdReader;

  @Mock
  private IMetricPipelineReader pipelineReader;

  private DashboardService service;

  @BeforeEach
  void setUp() {
    service = new DashboardService(demandRepository, bugRepository, thresholdReader, pipelineReader);
  }

  @Test
  void getOverviewShouldReturnSixZeroKpisWhenNoData() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());

    MetricOverviewDto dto = service.getOverview(null, null);

    assertEquals(30, dto.getDays());
    assertEquals(6, dto.getKpis().size());
    Map<String, MetricOverviewDto.Kpi> kpis = dto.getKpis().stream()
        .collect(Collectors.toMap(MetricOverviewDto.Kpi::getKey, Function.identity()));
    assertTrue(kpis.keySet().containsAll(Arrays.asList("throughput", "leadTime", "cycleTime",
        "deployFrequency", "changeFailureRate", "mttr")));
    kpis.values().forEach(kpi -> {
      assertEquals(0.0, kpi.getValue(), 0.0);
      assertEquals(0.0, kpi.getDelta(), 0.0);
      assertNotNull(kpi.getTrend());
      assertEquals(5, kpi.getTrend().size());
    });
    assertFalse(kpis.get("throughput").getAbnormal());
    assertFalse(kpis.get("leadTime").getAbnormal());
    assertFalse(kpis.get("cycleTime").getAbnormal());
    assertTrue(kpis.get("deployFrequency").getAbnormal());
    assertEquals("低于预警值 6 次/周", kpis.get("deployFrequency").getAbnormalText());
    assertFalse(kpis.get("changeFailureRate").getAbnormal());
    assertFalse(kpis.get("mttr").getAbnormal());
  }

  @Test
  void getOverviewShouldClampDaysBetweenDefaultAndMax() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());

    assertEquals(30, service.getOverview(0, null).getDays());
    assertEquals(365, service.getOverview(500, null).getDays());
    assertEquals(7, service.getOverview(7, null).getDays());
  }

  @Test
  void getOverviewShouldFallbackWhenExternalReadersFail() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());
    when(thresholdReader.getMetricThreshold()).thenThrow(new IllegalStateException("config down"));
    when(pipelineReader.listPipelineRuns(anyLong(), anyLong()))
        .thenThrow(new IllegalStateException("pipeline down"));

    MetricOverviewDto dto = service.getOverview(7, "space-1");

    assertEquals(6, dto.getKpis().size());
    MetricOverviewDto.Kpi deploy = dto.getKpis().stream()
        .filter(kpi -> "deployFrequency".equals(kpi.getKey())).findFirst().orElseThrow(AssertionError::new);
    assertTrue(deploy.getAbnormal());
    assertEquals("低于预警值 6 次/周", deploy.getAbnormalText());
  }

  @Test
  void getDeliveryShouldReturnEmptyStructuresWhenNoDemands() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());

    MetricDeliveryDto dto = service.getDelivery(7, null);

    assertNotNull(dto.getCycleBreakdown());
    assertEquals(3, dto.getCycleBreakdown().getPhases().size());
    assertNotNull(dto.getWipStatus());
    assertEquals(0, dto.getWipStatus().getTotal());
    assertNotNull(dto.getFlowTrend());
    assertNotNull(dto.getDemandTypes());
  }

  @Test
  void getQualityShouldReturnEmptyStructuresWhenNoData() {
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());

    MetricQualityDto dto = service.getQuality(7, null);

    assertNotNull(dto.getBugTrend());
    assertNotNull(dto.getMetrics());
    assertNotNull(dto.getEnvDistribution());
  }

  @Test
  void getStabilityShouldReturnZeroSummaryWhenNoRunsAndIssues() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());

    MetricStabilityDto dto = service.getStability(7, null);

    assertNotNull(dto.getDeployTrend());
    assertEquals(0, dto.getSummary().getTotal());
    assertEquals(0, dto.getSummary().getSuccess());
    assertEquals(0, dto.getSummary().getFailed());
    assertNotNull(dto.getHealth());
  }

  @Test
  void getEfficiencyShouldReturnStageAndTrendStructuresWithoutRuns() {
    MetricEfficiencyDto dto = service.getEfficiency(7, null);

    assertNotNull(dto.getPipelineTrend());
    assertEquals(3, dto.getStages().size());
    assertTrue(dto.getFailureNodes().isEmpty());
  }

  @Test
  void getRisksShouldReturnEmptySummaryWhenNoData() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());
    when(bugRepository.getAllBugs()).thenReturn(Collections.emptyList());

    MetricRisksDto dto = service.getRisks(null);

    assertTrue(dto.getItems().isEmpty());
    assertEquals(0, dto.getSummary().getOverdue());
    assertEquals(0, dto.getSummary().getAging());
    assertEquals(0, dto.getSummary().getBlocked());
  }

  @Test
  void getRisksShouldIgnoreCompletedDemandsAndPublishedBugs() {
    DemandBO demand = new DemandBO();
    demand.setDemandId("dm1");
    demand.setStatus(DemandStatus.ACCEPT_PASSED.getType());
    BugBO bug = new BugBO();
    bug.setBugId("bg1");
    bug.setStatus(BugStatus.PUBLISHED.getType());
    when(demandRepository.getAllDemands()).thenReturn(Collections.singletonList(demand));
    when(bugRepository.getAllBugs()).thenReturn(Collections.singletonList(bug));

    MetricRisksDto dto = service.getRisks(null);

    assertTrue(dto.getItems().isEmpty());
    assertEquals(0, dto.getSummary().getOverdue());
  }
}
