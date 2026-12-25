package com.zj.metrics.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.metric.MetricResultBO;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.domain.repository.metric.IMetricResultQueryRepository;
import com.zj.metrics.entity.BugStatusStatisticsDto;
import com.zj.metrics.entity.DemandDelayWorkloadDto;
import com.zj.metrics.entity.DemandStatisticsDto;
import com.zj.metrics.entity.DemandStatusStatisticsDto;
import com.zj.metrics.entity.HealthyMetricDto;
import com.zj.metrics.entity.HealthyStatisticsDto;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 指标查询服务测试：锁定需求按客户价值分组统计、需求状态占比计算与未知状态过滤、
 * 系统健康分读取以及各类指标结果向视图对象的字段映射。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class MetricsServiceTest {

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private IMetricResultQueryRepository metricResultRepository;

  private MetricsService service;

  @BeforeEach
  void setUp() {
    service = new MetricsService(demandRepository, metricResultRepository);
  }

  @Test
  void getDemandStatisticsShouldGroupByCustomerValueAndFilterBlank() {
    List<DemandBO> demands = Arrays.asList(
        demand("核心客户", 3, 1),
        demand("核心客户", 5, 2),
        demand("普通客户", 2, 1),
        demand(" ", 100, 1),
        demand(null, 200, 1),
        null);
    when(demandRepository.getAllDemands()).thenReturn(demands);

    List<DemandStatisticsDto> result = service.getDemandStatistics();

    assertEquals(4, result.size());
    assertEquals(2, findDemandStat(result, "核心客户", "需求个数").getDataValue());
    assertEquals(8, findDemandStat(result, "核心客户", "需求统计时长").getDataValue());
    assertEquals(1, findDemandStat(result, "普通客户", "需求个数").getDataValue());
    assertEquals(2, findDemandStat(result, "普通客户", "需求统计时长").getDataValue());
  }

  @Test
  void getDemandStatisticsShouldReturnEmptyWhenNoDemands() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());

    assertTrue(service.getDemandStatistics().isEmpty());
  }

  @Test
  void getDemandStatusStatisticsShouldComputePercentAndIgnoreUnknownStatus() {
    List<DemandBO> demands = Arrays.asList(
        demand("A", 1, DemandStatus.WORKING.getType()),
        demand("A", 1, DemandStatus.WORKING.getType()),
        demand("A", 1, DemandStatus.ACCEPTED.getType()),
        demand("A", 1, 99));
    when(demandRepository.getAllDemands()).thenReturn(demands);

    List<DemandStatusStatisticsDto> result = service.getDemandStatusStatistics();

    assertEquals(2, result.size());
    assertEquals(50.0, findStatusStat(result, DemandStatus.WORKING.getDesc()).getPercent(), 0.0);
    assertEquals(25.0, findStatusStat(result, DemandStatus.ACCEPTED.getDesc()).getPercent(), 0.0);
  }

  @Test
  void getDemandStatusStatisticsShouldRoundPercentToOneDecimal() {
    List<DemandBO> demands = Arrays.asList(
        demand("A", 1, DemandStatus.WORKING.getType()),
        demand("A", 1, DemandStatus.WORKING.getType()),
        demand("A", 1, 99));
    when(demandRepository.getAllDemands()).thenReturn(demands);

    List<DemandStatusStatisticsDto> result = service.getDemandStatusStatistics();

    assertEquals(1, result.size());
    assertEquals(66.7, result.get(0).getPercent(), 0.0);
    assertEquals(DemandStatus.WORKING.getDesc(), result.get(0).getStatusName());
  }

  @Test
  void getDemandStatusStatisticsShouldReturnEmptyWhenNoDemands() {
    when(demandRepository.getAllDemands()).thenReturn(Collections.emptyList());

    assertTrue(service.getDemandStatusStatistics().isEmpty());
  }

  @Test
  void getSystemHealthyShouldReturnZeroWhenNoMetricResult() {
    when(metricResultRepository.getLatestMetricByType("system_health", "系统健康评分"))
        .thenReturn(null);

    HealthyMetricDto result = service.getSystemHealthy();

    assertEquals(0, result.getHealthyValue());
    verify(metricResultRepository).getLatestMetricByType("system_health", "系统健康评分");
  }

  @Test
  void getSystemHealthyShouldTruncateLatestMetricValue() {
    when(metricResultRepository.getLatestMetricByType("system_health", "系统健康评分"))
        .thenReturn(metricResult("系统健康评分", 87.6, 2000L));

    HealthyMetricDto result = service.getSystemHealthy();

    assertEquals(87, result.getHealthyValue());
  }

  @Test
  void getDemandWorkloadShouldDelegateWithDemandDelayTagAndMapFields() {
    when(metricResultRepository.getDemandDelayWorkLoadByTag("demand_delay", 1000L))
        .thenReturn(Collections.singletonList(metricResult("需求工时", 12.5, 1000L)));

    List<DemandDelayWorkloadDto> result = service.getDemandWorkload(1000L);

    assertEquals(1, result.size());
    assertEquals("需求工时", result.get(0).getMetricName());
    assertEquals(12.5, result.get(0).getValue(), 0.0);
    assertEquals(1000L, result.get(0).getTime());
    verify(metricResultRepository).getDemandDelayWorkLoadByTag("demand_delay", 1000L);
  }

  @Test
  void getBugStatusStatisticsShouldDelegateWithBugTagAndMapFields() {
    when(metricResultRepository.getDemandDelayWorkLoadByTag("bug_statistics", 2000L))
        .thenReturn(Collections.singletonList(metricResult("处理中", 4.0, 2000L)));

    List<BugStatusStatisticsDto> result = service.getBugStatusStatistics(2000L);

    assertEquals(1, result.size());
    assertEquals("处理中", result.get(0).getStatusName());
    assertEquals(4.0, result.get(0).getValue(), 0.0);
    assertEquals(2000L, result.get(0).getTime());
    verify(metricResultRepository).getDemandDelayWorkLoadByTag("bug_statistics", 2000L);
  }

  @Test
  void getSystemHealthyStatisticsShouldDelegateWithSystemHealthTagAndMapFields() {
    when(metricResultRepository.getDemandDelayWorkLoadByTag("system_health", 3000L))
        .thenReturn(Collections.singletonList(metricResult("系统健康评分", 68.5, 3000L)));

    List<HealthyStatisticsDto> result = service.getSystemHealthyStatistics(3000L);

    assertEquals(1, result.size());
    assertEquals("系统健康评分", result.get(0).getTypeName());
    assertEquals(68.5, result.get(0).getValue(), 0.0);
    assertEquals(3000L, result.get(0).getTime());
    verify(metricResultRepository).getDemandDelayWorkLoadByTag("system_health", 3000L);
  }

  @Test
  void statisticQueriesShouldReturnEmptyWhenRepositoryHasNoResult() {
    when(metricResultRepository.getDemandDelayWorkLoadByTag("demand_delay", 1L))
        .thenReturn(Collections.emptyList());
    when(metricResultRepository.getDemandDelayWorkLoadByTag("bug_statistics", 2L))
        .thenReturn(Collections.emptyList());
    when(metricResultRepository.getDemandDelayWorkLoadByTag("system_health", 3L))
        .thenReturn(Collections.emptyList());

    assertTrue(service.getDemandWorkload(1L).isEmpty());
    assertTrue(service.getBugStatusStatistics(2L).isEmpty());
    assertTrue(service.getSystemHealthyStatistics(3L).isEmpty());
  }

  private DemandStatisticsDto findDemandStat(List<DemandStatisticsDto> result, String demandType,
      String dataType) {
    Optional<DemandStatisticsDto> dto = result.stream()
        .filter(item -> demandType.equals(item.getDemandType()) && dataType.equals(item.getDataType()))
        .findFirst();
    assertTrue(dto.isPresent());
    return dto.get();
  }

  private DemandStatusStatisticsDto findStatusStat(List<DemandStatusStatisticsDto> result,
      String statusName) {
    Optional<DemandStatusStatisticsDto> dto = result.stream()
        .filter(item -> statusName.equals(item.getStatusName())).findFirst();
    assertTrue(dto.isPresent());
    return dto.get();
  }

  private DemandBO demand(String customerValue, Integer workload, Integer status) {
    DemandBO demand = new DemandBO();
    demand.setCustomerValue(customerValue);
    demand.setWorkload(workload);
    demand.setStatus(status);
    return demand;
  }

  private MetricResultBO metricResult(String resultName, Double value, Long createTime) {
    MetricResultBO metricResult = new MetricResultBO();
    metricResult.setResultName(resultName);
    metricResult.setValue(value);
    metricResult.setCreateTime(createTime);
    return metricResult;
  }
}
