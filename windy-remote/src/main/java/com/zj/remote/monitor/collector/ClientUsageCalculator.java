package com.zj.remote.monitor.collector;

import com.zj.contract.model.monitor.ClientPoolMetric;
import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PoolUsage;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * client 使用率计算。
 *
 * <p>单池压力 =（执行中 + 排队）/ 并发上限。分母用 maxPoolSize 而不是
 * maxPoolSize + queueSize：队列只是缓冲，不是处理能力；压力超过 100% 恰好表示
 * 积压深度已经超过池的并发能力。</p>
 *
 * <p>整体使用率取所有业务池压力的最大值，不做平均：一条流水线同一时刻只占一个节点，
 * 不同阶段落在不同池里，任一池打满就会卡住整条链路；平均会让已饱和的池被空闲池稀释。</p>
 *
 * <p>基础设施池不参与计算：它们是单线程 + 合并队列，语义是"合并请求"而不是"排队",
 * 按同一公式会恒等于 0% 或瞬间 200%，且被丢弃只影响通知与插件同步，不代表业务过载。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
public final class ClientUsageCalculator {

  /**
   * 不参与业务使用率的池：事件派发（CallerRuns 兜底）、插件刷新与通知重试（单飞 + 队列 1）
   */
  private static final Set<String> INFRASTRUCTURE_POOLS = Collections.unmodifiableSet(
      new HashSet<>(Arrays.asList("pipeline-event-", "plugin-refresh-", "notify-persist-")));

  /**
   * 状态轮询池：它的 activeCount 是"正在查询的节点"，这些节点同时也在 waitQuerySize 里，
   * 计入压力但不计入在途数，否则同一批节点会被算两遍
   */
  private static final String QUERY_LOOP_POOL = "query-loop-thread-";

  private static final String STATE_REJECTING = "REJECTING";
  private static final String LEVEL_IDLE = "IDLE";
  private static final String LEVEL_NORMAL = "NORMAL";
  private static final String LEVEL_BUSY = "BUSY";
  private static final String LEVEL_SATURATED = "SATURATED";
  private static final String LEVEL_REJECTING = "REJECTING";

  /**
   * 压力 70% 起算繁忙：再往上只剩不到三成余量，突发流量会直接进入排队
   */
  private static final int BUSY_PRESSURE = 70;

  private static final int FULL_PERCENT = 100;

  private ClientUsageCalculator() {
  }

  /**
   * @param collect       池指标快照，采集失败时为 null
   * @param waitQuerySize DelayQueue 中等待状态回执的节点数
   * @param waitNodeSize  WAIT 节点中正在等待计时的数量
   * @return 采集不可用时返回 null，调用方按"监控不可用"处理，而不是按 0% 处理
   */
  public static ClientUsage calculate(ThreadPoolCollect collect, Integer waitQuerySize,
      Integer waitNodeSize) {
    if (Objects.isNull(collect) || Objects.isNull(collect.getPools())
        || collect.getPools().isEmpty()) {
      return null;
    }
    int waitQuery = zeroIfNull(waitQuerySize);
    int waitNode = zeroIfNull(waitNodeSize);
    List<PoolUsage> poolUsages = new ArrayList<>();
    int sumActive = 0;
    int sumMax = 0;
    int maxPressure = 0;
    String bottleneck = null;
    int inFlight = waitQuery + waitNode;
    boolean rejecting = false;

    for (ClientPoolMetric pool : collect.getPools()) {
      if (Objects.isNull(pool) || INFRASTRUCTURE_POOLS.contains(pool.getName())) {
        continue;
      }
      Integer maxPoolSize = pool.getMaxPoolSize();
      if (Objects.isNull(maxPoolSize) || maxPoolSize <= 0) {
        continue;
      }
      int active = zeroIfNull(pool.getActiveCount());
      int queue = zeroIfNull(pool.getQueueSize());
      int pressure = (int) ((long) (active + queue) * FULL_PERCENT / maxPoolSize);

      PoolUsage usage = new PoolUsage();
      usage.setName(pool.getName());
      usage.setActiveCount(active);
      usage.setQueueSize(queue);
      usage.setMaxPoolSize(maxPoolSize);
      usage.setPressurePercent(pressure);
      usage.setSaturated(pressure >= FULL_PERCENT);
      poolUsages.add(usage);

      sumActive += active;
      sumMax += maxPoolSize;
      if (pressure > maxPressure) {
        maxPressure = pressure;
        bottleneck = pool.getName();
      }
      if (STATE_REJECTING.equals(pool.getState())) {
        rejecting = true;
      }
      if (!QUERY_LOOP_POOL.equals(pool.getName())) {
        inFlight += active;
      }
    }
    //一个业务池都没扫到说明快照结构不对，此时给 0% 会误导成"完全空闲"
    if (poolUsages.isEmpty()) {
      return null;
    }

    poolUsages.sort(Comparator.comparing(PoolUsage::getPressurePercent).reversed());

    ClientUsage clientUsage = new ClientUsage();
    clientUsage.setUsagePercent(Math.min(FULL_PERCENT, maxPressure));
    clientUsage.setBottleneckPool(bottleneck);
    clientUsage.setResourceUsagePercent(
        sumMax == 0 ? 0 : Math.min(FULL_PERCENT, sumActive * FULL_PERCENT / sumMax));
    clientUsage.setInFlightTaskCount(inFlight);
    clientUsage.setWaitQuerySize(waitQuery);
    clientUsage.setWaitNodeSize(waitNode);
    clientUsage.setLevel(resolveLevel(rejecting, maxPressure, sumActive, waitQuery + waitNode));
    clientUsage.setPools(poolUsages);
    return clientUsage;
  }

  /**
   * 拒绝优先于压力：采样窗口内被拒或丢弃过任务，说明容量已经真实不够，
   * 此时百分比可能因为拒绝得太快而回落，只看百分比会漏掉这次过载
   */
  private static String resolveLevel(boolean rejecting, int maxPressure, int sumActive,
      int totalWaitSize) {
    if (rejecting) {
      return LEVEL_REJECTING;
    }
    if (maxPressure >= FULL_PERCENT) {
      return LEVEL_SATURATED;
    }
    if (maxPressure >= BUSY_PRESSURE) {
      return LEVEL_BUSY;
    }
    if (maxPressure == 0 && sumActive == 0 && totalWaitSize == 0) {
      return LEVEL_IDLE;
    }
    return LEVEL_NORMAL;
  }

  private static int zeroIfNull(Integer value) {
    return Objects.isNull(value) ? 0 : value;
  }
}
