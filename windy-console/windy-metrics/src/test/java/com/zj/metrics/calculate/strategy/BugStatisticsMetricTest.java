package com.zj.metrics.calculate.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricResultBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.DimensionType;
import com.zj.domain.repository.demand.IBugQueryRepository;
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
 * 缺陷状态指标测试：锁定空列表不计算、按状态分组统计并追加缺陷总数、
 * 未知状态被忽略且保存结果数量等于返回数量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class BugStatisticsMetricTest {

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IMetricResultCommandRepository metricResultRepository;

  @Mock
  private IBugQueryRepository bugRepository;

  private BugStatisticsMetric metric;

  @BeforeEach
  void setUp() {
    metric = new BugStatisticsMetric(uniqueIdService, metricResultRepository, bugRepository);
  }

  @Test
  void metricTypeAndMatchShouldFollowBugStatusRule() {
    assertEquals("bug_statistics", metric.getMetricType());
    assertTrue(metric.matchMetric("bug", "status"));
    assertFalse(metric.matchMetric("bug", "delay"));
    assertFalse(metric.matchMetric("demand", "status"));
    assertFalse(metric.matchMetric(null, null));
  }

  @Test
  void calculateMetricShouldReturnZeroWhenNoNotCompleteBugs() {
    when(bugRepository.getAllNotCompleteBugs()).thenReturn(Collections.emptyList());

    assertEquals(0, metric.calculateMetric(definition(), Collections.emptyList()));

    verifyNoInteractions(uniqueIdService, metricResultRepository);
  }

  @Test
  void calculateMetricShouldReturnZeroWhenBugListIsNull() {
    when(bugRepository.getAllNotCompleteBugs()).thenReturn(null);

    assertEquals(0, metric.calculateMetric(definition(), Collections.emptyList()));

    verifyNoInteractions(uniqueIdService, metricResultRepository);
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldGroupByKnownStatusAndAppendBugTotal() {
    List<BugBO> bugs = Arrays.asList(bug(2), bug(2), bug(1), bug(99));
    when(bugRepository.getAllNotCompleteBugs()).thenReturn(bugs);
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    Integer count = metric.calculateMetric(definition(), Collections.emptyList());

    assertEquals(3, count);
    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(3, results.size());
    assertEquals(2.0, results.get(BugStatus.WORKING.getDesc()).getValue(), 0.0);
    assertEquals(1.0, results.get(BugStatus.NOT_HANDLE.getDesc()).getValue(), 0.0);
    assertEquals(4.0, results.get(MetricNameType.BUG_TOTAL.getMetricName()).getValue(), 0.0);
    results.values().forEach(result -> {
      assertEquals("def-1", result.getMetricId());
      assertEquals("bug_statistics", result.getTag());
      assertEquals(DimensionType.STATISTICS.getType(), result.getDimension());
      assertNull(result.getResultType());
      assertNotNull(result.getCreateTime());
    });
  }

  @Test
  @SuppressWarnings("unchecked")
  void calculateMetricShouldOnlySaveBugTotalWhenAllStatusesUnknown() {
    when(bugRepository.getAllNotCompleteBugs()).thenReturn(Arrays.asList(bug(99), bug(98)));
    when(uniqueIdService.getUniqueId()).thenReturn("uid");
    when(metricResultRepository.batchSaveResult(anyList())).thenReturn(true);

    Integer count = metric.calculateMetric(definition(), Collections.emptyList());

    assertEquals(1, count);
    Map<String, MetricResultBO> results = captureSavedByName();
    assertEquals(1, results.size());
    MetricResultBO total = results.get(MetricNameType.BUG_TOTAL.getMetricName());
    assertEquals(2.0, total.getValue(), 0.0);
  }

  private Map<String, MetricResultBO> captureSavedByName() {
    ArgumentCaptor<List<MetricResultBO>> captor = ArgumentCaptor.forClass(List.class);
    verify(metricResultRepository).batchSaveResult(captor.capture());
    return captor.getValue().stream()
        .collect(Collectors.toMap(MetricResultBO::getResultName, Function.identity()));
  }

  private BugBO bug(Integer status) {
    BugBO bug = new BugBO();
    bug.setStatus(status);
    return bug;
  }

  private MetricDefinitionBO definition() {
    MetricDefinitionBO definition = new MetricDefinitionBO();
    definition.setMetricId("def-1");
    return definition;
  }
}
