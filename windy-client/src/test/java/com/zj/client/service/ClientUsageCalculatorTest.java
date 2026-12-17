package com.zj.client.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
    //10 个线程跑满还排了 20 个，压力是并发能力的 3 倍
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("long-running-", 10, 20, 10, "SATURATED")), 0, 0);

    assertEquals(100, usage.getUsagePercent().intValue(), "整体百分比按 100 封顶");
    assertEquals("SATURATED", usage.getLevel());
    PoolUsage detail = usage.getPools().get(0);
    assertEquals(300, detail.getPressurePercent().intValue(), "明细保留原始倍数");
    assertTrue(detail.getSaturated());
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

    assertEquals(7, usage.getInFlightTaskCount().intValue(), "= waitQuerySize 5 + 触发池 2");
    assertEquals(5, usage.getWaitQuerySize().intValue());
    //轮询压力照常参与百分比：7/80 取整 8%，高于 pipeline 的 6%
    assertEquals(8, usage.getUsagePercent().intValue());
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
  void rejectedWindowShouldOutrankPercent() {
    //拒绝发生后压力已经回落，只看百分比会漏掉这次过载
    ClientUsage usage = ClientUsageCalculator.calculate(collect(
        pool("pipeline-thread-", 0, 0, 30, "REJECTING")), 0, 0);

    assertEquals(0, usage.getUsagePercent().intValue());
    assertEquals("REJECTING", usage.getLevel());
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

  private static ThreadPoolCollect collect(ClientPoolMetric... metrics) {
    ThreadPoolCollect collect = new ThreadPoolCollect();
    collect.setPools(new ArrayList<>(Arrays.asList(metrics)));
    return collect;
  }
}
