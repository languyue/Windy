package com.zj.contract.model.monitor;

import java.util.List;
import lombok.Data;

/**
 * 实例（client / master）使用率快照。
 *
 * <p>使用率不能把各池的 active 相加再除以 max 之和：一条流水线同一时刻只占一个节点，
 * 不同阶段落在不同池里，任一池打满就会卡住整条链路。相加再平均会让一个已经饱和的池
 * 被大量空闲池稀释，所以整体百分比取"最紧的业务池容量使用率"。</p>
 *
 * <p>字段全部由服务端算好，界面直接消费结论，不要在前端再做口径换算。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ClientUsage {

  /**
   * 整体使用率 0~100，取瓶颈业务池的容量使用率（max(线程利用率, 队列利用率)）并按 100 封顶。
   * 轮询池（query-loop）不参与
   */
  private Integer usagePercent;

  /**
   * 使用率等级：IDLE / NORMAL / BUSY / SATURATED / REJECTING。
   * REJECTING 表示近 5 分钟窗口内已有任务被拒或丢弃，此时百分比可能还没顶满
   */
  private String level;

  /**
   * 当前容量使用率最大的业务池名，整体使用率就是它的容量使用率。
   * 全部业务池都空闲时为 null
   */
  private String bottleneckPool;

  /**
   * 线程占用率 = 所有业务池 activeCount 之和 / maxPoolSize 之和 * 100。
   * 与 usagePercent 的区别：这里不包含排队，只反映"线程用了多少"；
   * 排队很深但线程没占满时，usagePercent 高而这里低
   */
  private Integer resourceUsagePercent;

  /**
   * 核心线程占用率 = 所有业务池 activeCount 之和 / corePoolSize 之和 * 100，封顶 100。
   * 接近 100 说明核心线程已经吃满，突发流量会开始占用扩容线程甚至排队
   */
  private Integer coreUsagePercent;

  /**
   * 在途业务任务数 = max(waitQuerySize, waitNodeSize) + 业务池执行中节点数。
   *
   * <p>waitQuerySize 是 DelayQueue 中等待状态回执的节点总数，WAIT 节点也在其中，
   * waitNodeSize 是它的子集，两者相加会重复计数，因此取较大者；
   * 轮询池 activeCount 本来就是这批节点，不能再加；
   * 基础设施池（事件派发、插件刷新、通知重试）不算业务在途。</p>
   */
  private Integer inFlightTaskCount;

  /**
   * 等待状态回执的节点数，即 DelayQueue 里等待轮询的 RUNNING 节点（含 WAIT 节点）
   */
  private Integer waitQuerySize;

  /**
   * 正在等待计时的 WAIT 节点数，它是 waitQuerySize 的子集，不占线程
   */
  private Integer waitNodeSize;

  /**
   * 近 5 分钟业务池被拒绝/丢弃任务数之和
   */
  private Long recentRejectedCount;

  /**
   * 近 5 分钟业务池完成吞吐之和（每分钟）
   */
  private Long recentCompletedPerMin;

  /**
   * 近 5 分钟业务池慢任务数之和
   */
  private Long recentSlowCount;

  /**
   * 近 5 分钟业务池排队等待时长峰值（毫秒）
   */
  private Long recentWaitMaxMs;

  /**
   * 池明细，按容量使用率从高到低排序（含轮询池，轮询池带 pollingPool=true 标记）
   */
  private List<PoolUsage> pools;
}
