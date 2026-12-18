package com.zj.client.service;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.remote.monitor.collector.ClientUsageCalculator;
import com.zj.contract.model.monitor.ClientPoolMetric;
import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PoolUsage;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/**
 * 使用率口径的回归：百分比是容量判断与界面进度条的唯一来源，口径变化会让
 * "还能不能接新任务"的结论跟着漂移，这里把每种场景的判定锁死。
 *
 * @author guyuelan
 */
public class ClientUsageCalculatorTest {

  @Test
  void unavailableSnapshotShouldReturnNull() {
    assertNull(ClientUsageCalculator.calculate(null, 10, 5), "采集失败必须返回 null 而不是 0%");

    ThreadPoolCollect empty = new ThreadPoolCollect();
    empty.setPools(Collections.emptyList());
    assertNull(ClientUsageCalculator.calculate(empty, 10, 5), "空快照同样表示监控不可用");
  }

  @Test
  void idleClientShouldReportZeroWithoutBottleneck() {
    ClientUsage usage = ClientUsageCalculator.calculate(
        collect(pool("pipeline-thread-", 0, 0, 30, "IDLE")), 0, 0);

    assertEquals(0, usage.getUsagePercent().intValue());
    assertEquals(0, usage.getResourceUsagePercent().intValue());
    assertEquals(0, usage.getInFlightTaskCount().intValue());
    assertEquals("IDLE", usage.getLevel());
    assertNull(usage.getBottleneckPool());
  }

  @Test
  void overallPercentShouldTakeBottleneckInsteadOfAverage() {
    //pipeline 用了 50%，long-running 用了 80%，平均只有 65%；结论必须是 80%
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 15, 0, 30, "HEALTHY"),
        pool("long-running-", 8, 0, 10, "HEALTHY")), 0, 0);

    assertEquals(80, usage.getUsagePercent().intValue(), "空闲池不能稀释饱和池");
    assertEquals("long-running-", usage.getBottleneckPool());
    assertEquals("BUSY", usage.getLevel());
    //资源占用不含排队，是 active 之和除以 max 之和
    assertEquals(57, usage.getResourceUsagePercent().intValue());
  }

  @Test
  void queueShouldPileUpPressureAndCapOverallPercent() {
    //10 个线程全部跑满且还有 20 个排队，说明队列与线程都已承压：线程利用率 100%，饱和
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("long-running-", 10, 20, 10, "SATURATED")), 0, 0);

    assertEquals(100, usage.getUsagePercent().intValue(), "整体百分比按 100 封顶");
    assertEquals("SATURATED", usage.getLevel());
    PoolUsage detail = usage.getPools().get(0);
    assertEquals(100, detail.getThreadUtilizationPercent().intValue());
    assertEquals(100, detail.getCapacityPercent().intValue());
    assertEquals(100, detail.getPressurePercent().intValue(), "兼容别名与新容量口径同值");
    assertTrue(detail.getSaturated());
  }

  @Test
  void queueCapacityShouldDecideSaturation() {
    //ThreadPoolExecutor：core 10 / max 30 / 队列 100。active=10 且排队 20 时线程还没扩容、
    //队列只用 20%，旧口径 (10+20)/30=100% 会误判成饱和
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 10, 20, 30, 10, 100, "HEALTHY")), 0, 0);

    PoolUsage detail = usage.getPools().get(0);
    assertEquals(33, detail.getThreadUtilizationPercent().intValue());
    assertEquals(100, detail.getCoreUtilizationPercent().intValue());
    assertEquals(20, detail.getQueueUtilizationPercent().intValue());
    assertEquals(33, detail.getCapacityPercent().intValue());
    assertFalse(detail.getSaturated(), "队列没满、线程没顶满就不是饱和");
    assertEquals(33, usage.getUsagePercent().intValue());
    assertEquals("NORMAL", usage.getLevel());
  }

  @Test
  void threadsExhaustedWithQueueShouldBeSaturated() {
    //max 线程全部占用且还有任务在排队，下一个任务必然被拒
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 30, 1, 30, 10, 100, "HEALTHY")), 0, 0);

    PoolUsage detail = usage.getPools().get(0);
    assertEquals(100, detail.getCapacityPercent().intValue());
    assertTrue(detail.getSaturated());
    assertEquals("SATURATED", usage.getLevel());
  }

  @Test
  void queueFullShouldBeSaturatedEvenThreadsNotAtMax() {
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 10, 100, 30, 10, 100, "HEALTHY")), 0, 0);

    PoolUsage detail = usage.getPools().get(0);
    assertEquals(100, detail.getQueueUtilizationPercent().intValue());
    assertEquals(100, detail.getCapacityPercent().intValue());
    assertTrue(detail.getSaturated());
    assertEquals("SATURATED", usage.getLevel());
  }

  @Test
  void infrastructurePoolsShouldNotCount() {
    //事件派发池单线程且 CallerRuns，队列打满也不代表业务过载
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-event-", 1, 1000, 1, "SATURATED"),
        pool("plugin-refresh-", 1, 1, 1, "REJECTING"),
        pool("pipeline-thread-", 3, 0, 30, "HEALTHY")), 0, 0);

    assertEquals(10, usage.getUsagePercent().intValue(), "基础设施池不参与百分比");
    assertEquals("NORMAL", usage.getLevel(), "基础设施池的 REJECTING 不能升级业务等级");
    assertEquals("pipeline-thread-", usage.getBottleneckPool());
    assertEquals(1, usage.getPools().size());
  }

  @Test
  void inFlightShouldNotDoubleCountQueryLoop() {
    //5 个节点在等回执，其中 7 次查询正在轮询线程里跑，轮询节点不能重复计数
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 2, 0, 30, "HEALTHY"),
        pool("query-loop-thread-", 7, 0, 80, "HEALTHY")), 5, 0);

    assertEquals(7, usage.getInFlightTaskCount().intValue(), "= waitQuerySize 5 + 业务池 2");
    assertEquals(5, usage.getWaitQuerySize().intValue());
    //轮询池不参与业务使用率：pipeline 2/30 取整 6%
    assertEquals(6, usage.getUsagePercent().intValue());
    assertEquals("pipeline-thread-", usage.getBottleneckPool());
    PoolUsage polling = usage.getPools().stream()
        .filter(pool -> "query-loop-thread-".equals(pool.getName())).findFirst().orElse(null);
    assertTrue(polling != null && Boolean.TRUE.equals(polling.getPollingPool()), "轮询池需带标记");
  }

  @Test
  void waitNodesShouldCountAsInFlightWithoutPressure() {
    //WAIT 节点只占延迟队列槽位，不占线程：计入在途，但不能推高使用率
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 0, 0, 30, "IDLE")), 0, 12);

    assertEquals(12, usage.getInFlightTaskCount().intValue());
    assertEquals(12, usage.getWaitNodeSize().intValue());
    assertEquals(0, usage.getUsagePercent().intValue(), "等待节点不产生线程压力");
    assertEquals("NORMAL", usage.getLevel(), "有在途节点就不能判 IDLE");
  }

  @Test
  void waitNodeShouldBeSubsetOfWaitQuery() {
    //WAIT 节点本身就在 DelayQueue 里，waitQuery 含 waitNode，两者相加会重复
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 2, 0, 30, "HEALTHY")), 10, 3);

    assertEquals(12, usage.getInFlightTaskCount().intValue(), "= max(10, 3) + 业务池 2");
    assertEquals(10, usage.getWaitQuerySize().intValue());
    assertEquals(3, usage.getWaitNodeSize().intValue());
  }

  @Test
  void rejectedWindowShouldOutrankPercent() {
    //拒绝发生后压力已经回落，只看百分比会漏掉这次过载
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 0, 0, 30, "REJECTING")), 0, 0);

    assertEquals(0, usage.getUsagePercent().intValue());
    assertEquals("REJECTING", usage.getLevel());
  }

  @Test
  void recentWindowMetricsShouldAggregateBusinessPoolsOnly() {
    ClientPoolMetric pipeline = pool("pipeline-thread-", 2, 0, 30, 10, 100, "HEALTHY");
    pipeline.setRecentRejectedCount(2L);
    pipeline.setRecentCompletedPerMin(30L);
    pipeline.setRecentSlowCount(1L);
    pipeline.setWaitMsMax(1200L);
    ClientPoolMetric longRunning = pool("long-running-", 1, 0, 10, 5, 50, "HEALTHY");
    longRunning.setRecentRejectedCount(0L);
    longRunning.setRecentCompletedPerMin(10L);
    longRunning.setRecentSlowCount(0L);
    longRunning.setWaitMsMax(500L);
    ClientPoolMetric polling = pool("query-loop-thread-", 7, 0, 80, 20, 100, "HEALTHY");
    polling.setRecentRejectedCount(9L);
    polling.setRecentCompletedPerMin(99L);
    polling.setWaitMsMax(9999L);

    ClientUsage usage = ClientUsageCalculator.calculate(collect(pipeline, longRunning, polling), 0, 0);

    assertEquals(2L, usage.getRecentRejectedCount().longValue());
    assertEquals(40L, usage.getRecentCompletedPerMin().longValue());
    assertEquals(1L, usage.getRecentSlowCount().longValue());
    assertEquals(1200L, usage.getRecentWaitMaxMs().longValue());
    assertEquals("REJECTING", usage.getLevel(), "窗口内拒绝必须升级等级");
  }

  @Test
  void detailsShouldBeSortedByPressureDesc() {
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 3, 0, 30, "HEALTHY"),
        pool("long-running-", 5, 0, 10, "HEALTHY"),
        pool("external-io-", 10, 0, 40, "HEALTHY")), 0, 0);

    List<String> names = usage.getPools().stream()
        .map(PoolUsage::getName).collect(Collectors.toList());
    assertEquals(Arrays.asList("long-running-", "external-io-", "pipeline-thread-"), names);
  }

  @Test
  void poolWithoutMaxShouldBeSkipped() {
    ClientPoolMetric broken = pool("pipeline-thread-", 5, 0, 0, "HEALTHY");
    broken.setMaxPoolSize(null);
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        broken, pool("external-io-", 10, 0, 40, "HEALTHY")), 0, 0);

    assertEquals(25, usage.getUsagePercent().intValue(), "缺并发上限的池无法算压力，跳过");
    assertEquals("external-io-", usage.getBottleneckPool());
  }

  private static ClientPoolMetric pool(String name, int active, int queue, int max, String state) {
    ClientPoolMetric metric = new ClientPoolMetric();
    metric.setName(name);
    metric.setActiveCount(active);
    metric.setQueueSize(queue);
    metric.setMaxPoolSize(max);
    metric.setState(state);
    return metric;
  }

  private static ClientPoolMetric pool(String name, int active, int queue, int max, int core,
      int queueCapacity, String state) {
    ClientPoolMetric metric = pool(name, active, queue, max, state);
    metric.setCorePoolSize(core);
    metric.setQueueCapacity(queueCapacity);
    return metric;
  }

  private static ThreadPoolCollect collect(ClientPoolMetric... metrics) {
    ThreadPoolCollect collect = new ThreadPoolCollect();
    collect.setPools(new ArrayList<>(Arrays.asList(metrics)));
    return collect;
  }
}
