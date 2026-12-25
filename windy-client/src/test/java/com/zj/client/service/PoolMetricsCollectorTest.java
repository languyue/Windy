package com.zj.client.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.client.config.GlobalEnvConfig;
import com.zj.client.config.ThreadPoolConfig;
import com.zj.remote.monitor.collector.PoolMetricsCollector;
import com.zj.contract.model.monitor.ClientPoolMetric;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * 采集器的接线回归：client 的池全部以 WindyThreadPool 类型注册，
 * 换掉 @Bean 的返回类型或改池名都会让界面上的某个池凭空消失，这里锁住这份清单。
 *
 * @author guyuelan
 */
public class PoolMetricsCollectorTest {

  private static AnnotationConfigApplicationContext context;

  @BeforeAll
  static void startContext() {
    context = new AnnotationConfigApplicationContext();
    context.register(ThreadPoolConfig.class, GlobalEnvConfig.class);
    context.refresh();
  }

  @AfterAll
  static void closeContext() {
    if (context != null) {
      context.close();
    }
  }

  @Test
  void everyClientPoolShouldBeRegistered() {
    List<String> names = collect().getPools().stream()
        .map(ClientPoolMetric::getName).collect(Collectors.toList());
    assertEquals(12, names.size(), "client 的 12 个受管池都要出现在快照里，实际=" + names);
    assertTrue(names.contains("pipeline-thread-"), "缺 pipelinePool: " + names);
    assertTrue(names.contains("long-running-"), "缺 longRunningPool: " + names);
    assertTrue(names.contains("query-loop-thread-"), "缺 loopQueryPool: " + names);
    assertTrue(names.contains("cpu-bound-"), "缺 cpuBoundPool: " + names);
    assertTrue(names.contains("generate-"), "缺 generatePool: " + names);
    assertTrue(names.contains("external-io-"), "缺 externalIoPool: " + names);
    assertTrue(names.contains("pipeline-event-"), "缺 eventBusPool: " + names);
    assertTrue(names.contains("plugin-refresh-"), "缺 pluginRefreshPool: " + names);
    assertTrue(names.contains("notify-persist-"), "缺 notifyPersistPool: " + names);
    assertTrue(names.contains("build-worker-"), "缺 buildPool: " + names);
    assertTrue(names.contains("build-io-"), "缺 buildIoPool: " + names);
    assertTrue(names.contains("docker-build-"), "缺 dockerBuildPool: " + names);
  }

  @Test
  void snapshotShouldMatchConfiguredCapacity() {
    Map<String, ClientPoolMetric> metrics = collect().getPools().stream()
        .collect(Collectors.toMap(ClientPoolMetric::getName, Function.identity()));

    ClientPoolMetric pipeline = metrics.get("pipeline-thread-");
    assertEquals(10, pipeline.getCorePoolSize().intValue());
    assertEquals(30, pipeline.getMaxPoolSize().intValue());
    //队列容量必须等于 yml/code 里的配置值，画进度条的分母就是它
    assertEquals(100, pipeline.getQueueCapacity().intValue());
    assertEquals(100, pipeline.getQueueRemaining().intValue());
    assertEquals(0, pipeline.getQueueSize().intValue());
    //池刚初始化还没跑过任务
    assertEquals(0, pipeline.getActiveCount().intValue());
    assertEquals(0L, pipeline.getCompletedTaskCount().longValue());
    assertEquals("IDLE", pipeline.getState());
  }

  @Test
  void jvmThreadViewShouldBeConsistent() {
    ThreadPoolCollect collect = collect();
    assertTrue(collect.getJvmThreadCount() >= collect.getManagedThreadCount(),
        "JVM 线程总数必须不小于受管池线程数之和");
    assertNotNull(collect.getCollectTime());
    assertTrue(collect.getDeadlockedThreadCount() >= 0);
    assertTrue(collect.getPeakThreadCount() >= collect.getJvmThreadCount() - 1,
        "峰值线程数不应小于当前线程数");
  }

  private ThreadPoolCollect collect() {
    return context.getBean(PoolMetricsCollector.class).collect();
  }
}
