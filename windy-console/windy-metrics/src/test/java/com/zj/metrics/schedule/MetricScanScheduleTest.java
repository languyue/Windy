package com.zj.metrics.schedule;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.common.utils.TraceUtils;
import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricSourceBO;
import com.zj.domain.repository.metric.IMetricDefinitionQueryRepository;
import com.zj.domain.repository.metric.IMetricSourceQueryRepository;
import com.zj.metrics.calculate.MetricParser;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.task.TaskRejectedException;

/**
 * 指标扫描调度测试：锁定按定义逐个提交解析任务，线程池拒绝时跳过当前定义并继续后续定义。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class MetricScanScheduleTest {

  @Mock
  private IMetricSourceQueryRepository metricSourceRepository;

  @Mock
  private IMetricDefinitionQueryRepository metricDefinitionRepository;

  @Mock
  private MetricParser metricParser;

  @AfterEach
  void tearDown() {
    TraceUtils.removeTrace();
  }

  @Test
  void scanMetricsShouldParseEachDefinitionWithMetrics() {
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricDefinitionBO first = definition("d1", "缺陷状态");
    MetricDefinitionBO second = definition("d2", "需求延期");
    when(metricSourceRepository.loadYesterdaySourceData()).thenReturn(sources);
    when(metricDefinitionRepository.getAllMetricDefinitions()).thenReturn(Arrays.asList(first, second));
    when(metricParser.startParse(first, sources)).thenReturn(2);
    when(metricParser.startParse(second, sources)).thenReturn(1);
    MetricScanSchedule schedule = new MetricScanSchedule(metricSourceRepository,
        metricDefinitionRepository, metricParser, Runnable::run);

    schedule.scanMetrics();

    verify(metricParser).startParse(first, sources);
    verify(metricParser).startParse(second, sources);
  }

  @Test
  void scanMetricsShouldSkipRejectedDefinitionAndContinue() {
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricDefinitionBO first = definition("d1", "缺陷状态");
    MetricDefinitionBO second = definition("d2", "需求延期");
    when(metricSourceRepository.loadYesterdaySourceData()).thenReturn(sources);
    when(metricDefinitionRepository.getAllMetricDefinitions()).thenReturn(Arrays.asList(first, second));
    when(metricParser.startParse(second, sources)).thenReturn(1);
    AtomicInteger attempts = new AtomicInteger();
    Executor rejectingFirst = task -> {
      if (attempts.getAndIncrement() == 0) {
        throw new TaskRejectedException("metric parser pool is full");
      }
      task.run();
    };
    MetricScanSchedule schedule = new MetricScanSchedule(metricSourceRepository,
        metricDefinitionRepository, metricParser, rejectingFirst);

    schedule.scanMetrics();

    verify(metricParser, never()).startParse(eq(first), eq(sources));
    verify(metricParser).startParse(second, sources);
  }

  private MetricDefinitionBO definition(String metricId, String metricName) {
    MetricDefinitionBO definition = new MetricDefinitionBO();
    definition.setMetricId(metricId);
    definition.setMetricName(metricName);
    return definition;
  }
}
