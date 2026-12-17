package com.zj.contract.model.monitor;

import java.util.List;
import lombok.Data;

/**
 * client 使用率快照。
 *
 * <p>使用率不能把各池的 active 相加再除以 max 之和：一条流水线同一时刻只占一个节点，
 * 不同阶段落在不同池里，任一池打满就会卡住整条链路。相加再平均会让一个已经饱和的池
 * 被大量空闲池稀释，所以整体百分比取"最紧的业务池压力"。</p>
 *
 * <p>字段全部由服务端算好，界面直接消费结论，不要在前端再做口径换算。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ClientUsage {

  /**
   * 整体使用率 0~100，取瓶颈业务池的压力并按 100 封顶。
   * 超过并发能力的部分看 {@link #level} 与明细里的 pressurePercent
   */
  private Integer usagePercent;

  /**
   * 使用率等级：IDLE / NORMAL / BUSY / SATURATED / REJECTING。
   * REJECTING 表示采样窗口内已有任务被拒或丢弃，此时百分比可能还没顶满
   */
  private String level;

  /**
   * 当前压力最大的业务池名，整体使用率就是它的压力。
   * 全部业务池都空闲时为 null
   */
  private String bottleneckPool;

  /**
   * 线程资源占用率 = 所有业务池 activeCount 之和 / maxPoolSize 之和 * 100。
   * 与 usagePercent 的区别：这里不包含排队，只反映"算力用了多少"；
   * 排队很深但线程没占满时，usagePercent 高而这里低
   */
  private Integer resourceUsagePercent;

  /**
   * 在途业务任务数 = waitQuerySize + waitNodeSize + 触发类业务池的执行中节点数。
   * 已减去轮询池的 activeCount：轮询中的节点本来就在 waitQuerySize 里，加了会重复计数
   */
  private Integer inFlightTaskCount;

  /**
   * 等待状态回执的节点数，即 DelayQueue 里的业务节点
   */
  private Integer waitQuerySize;

  /**
   * 等待计时的节点数（WAIT 节点）。它不占线程，与 waitQuerySize 一样是纯在途量，
   * 不计入任何池的压力
   */
  private Integer waitNodeSize;

  /**
   * 参与计算的业务池明细，按压力从高到低排序
   */
  private List<PoolUsage> pools;
}
