package com.zj.master.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.adapter.monitor.collector.PoolMetricsCollector;
import com.zj.contract.monitor.ClientPoolMetric;
import com.zj.master.config.ThreadPoolConfig;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * master 侧的池采集接线：采集器由 ThreadPoolConfig 显式声明，
 * @Bean 的返回类型一旦退回 Executor，这里会直接变成空列表。
 *
 * @author guyuelan
 */
public class MasterPoolMetricsCollectorTest {

  private static AnnotationConfigApplicationContext context;

  @BeforeAll
  static void startContext() {
    context = new AnnotationConfigApplicationContext();
    context.register(ThreadPoolConfig.class);
    context.refresh();
  }

  @AfterAll
  static void closeContext() {
    if (context != null) {
      context.close();
    }
  }

  @Test
  void masterPoolsShouldBeCollected() {
    List<String> names = context.getBean(PoolMetricsCollector.class).collect().getPools().stream()
        .map(ClientPoolMetric::getName).collect(Collectors.toList());
    assertEquals(2, names.size(), "master 的 2 个受管池都要出现在快照里，实际=" + names);
    assertTrue(names.contains("master-pipeline-"), "缺 pipelineExecutorPool: " + names);
    assertTrue(names.contains("master-feature-"), "缺 featureExecutorPool: " + names);
  }

  @Test
  void collectorShouldBeExplicitlyDeclared() {
    assertTrue(context.containsBean("poolMetricsCollector"),
        "采集器必须由 ThreadPoolConfig 显式声明，不能依赖 @Component 扫描");
  }
}
