package com.zj.metrics.calculate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.metric.MetricDefinitionBO;
import com.zj.domain.entity.bo.metric.MetricSourceBO;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 指标解析器测试：锁定按定义匹配处理器、累加各处理器产出数量，
 * 无匹配直接返回 0，单个处理器异常或返回空不影响其余处理器。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class MetricParserTest {

  @Mock
  private IMetric firstMetric;

  @Mock
  private IMetric secondMetric;

  @Test
  void startParseShouldReturnZeroWhenNoHandlerMatched() {
    MetricDefinitionBO definition = definition();
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricParser parser = new MetricParser(Collections.singletonList(firstMetric));
    when(firstMetric.matchMetric("demand", "delay")).thenReturn(false);

    assertEquals(0, parser.startParse(definition, sources));

    verify(firstMetric, never()).calculateMetric(any(), anyList());
  }

  @Test
  void startParseShouldReturnCountOfMatchedHandler() {
    MetricDefinitionBO definition = definition();
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricParser parser = new MetricParser(Collections.singletonList(firstMetric));
    when(firstMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(firstMetric.calculateMetric(definition, sources)).thenReturn(3);

    assertEquals(3, parser.startParse(definition, sources));

    verify(firstMetric).calculateMetric(definition, sources);
  }

  @Test
  void startParseShouldSumCountsOfAllMatchedHandlers() {
    MetricDefinitionBO definition = definition();
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricParser parser = new MetricParser(Arrays.asList(firstMetric, secondMetric));
    when(firstMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(secondMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(firstMetric.calculateMetric(definition, sources)).thenReturn(2);
    when(secondMetric.calculateMetric(definition, sources)).thenReturn(4);

    assertEquals(6, parser.startParse(definition, sources));
  }

  @Test
  void startParseShouldContinueWhenHandlerThrows() {
    MetricDefinitionBO definition = definition();
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricParser parser = new MetricParser(Arrays.asList(firstMetric, secondMetric));
    when(firstMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(secondMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(firstMetric.calculateMetric(definition, sources))
        .thenThrow(new IllegalStateException("calculate failed"));
    when(secondMetric.calculateMetric(definition, sources)).thenReturn(5);

    assertEquals(5, parser.startParse(definition, sources));
  }

  @Test
  void startParseShouldTreatNullCountAsFailure() {
    MetricDefinitionBO definition = definition();
    List<MetricSourceBO> sources = Collections.singletonList(new MetricSourceBO());
    MetricParser parser = new MetricParser(Collections.singletonList(firstMetric));
    when(firstMetric.matchMetric("demand", "delay")).thenReturn(true);
    when(firstMetric.calculateMetric(definition, sources)).thenReturn(null);

    assertEquals(0, parser.startParse(definition, sources));
  }

  private MetricDefinitionBO definition() {
    MetricDefinitionBO definition = new MetricDefinitionBO();
    definition.setCategory("demand");
    definition.setCalcType("delay");
    return definition;
  }
}
