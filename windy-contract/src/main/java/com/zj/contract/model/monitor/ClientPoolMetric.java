package com.zj.contract.model.monitor;

import lombok.Data;

/**
 * 单个线程池的运行快照。
 *
 * <p>字段取自 ThreadPoolExecutor 的只读指标与本进程的滚动窗口统计，不在这里存历史：
 * 趋势由调用方按多次快照自行拼接，服务端只保证单个快照自洽。取值为 null 的字段在报文中
 * 会被写成 0，消费方按 0 处理即可，不要据此判断"字段缺失"。</p>
 *
 * <p>瞬时值之外，wait/recent 系列字段来自 5 分钟滚动窗口：拒绝、排队尖峰、长尾任务在两次
 * 采集之间就会消失，只看瞬时值会漏掉真实的过载。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ClientPoolMetric {

  /**
   * 池标识，取线程名前缀（如 pipeline-thread-），界面按这个值区分不同池
   */
  private String name;

  private Integer corePoolSize;

  private Integer maxPoolSize;

  /**
   * 当前线程数（含空闲线程）
   */
  private Integer poolSize;

  /**
   * 正在执行任务的线程数
   */
  private Integer activeCount;

  /**
   * 空闲线程数 = poolSize - activeCount
   */
  private Integer idleCount;

  /**
   * 当前排队任务数
   */
  private Integer queueSize;

  /**
   * 队列容量，无界队列为 -1
   */
  private Integer queueCapacity;

  /**
   * 队列剩余容量，无界队列为 -1
   */
  private Integer queueRemaining;

  /**
   * 近 5 分钟队列水位峰值：瞬时快照只能看到当下，两次采样之间的尖峰靠这个字段暴露
   */
  private Integer queueWatermark;

  /**
   * 历史最大线程数，用来判断池是否真的扩容过：core 与 max 之间的差值不代表已经用上
   */
  private Integer largestPoolSize;

  /**
   * 已完成任务数（累计）
   */
  private Long completedTaskCount;

  /**
   * 累计被拒绝任务数。拒绝意味着任务根本没进队列，和排队是两回事
   */
  private Long rejectedCount;

  /**
   * 累计慢任务数（单次执行超过 slowTaskThresholdMillis，默认 20 秒）
   */
  private Long slowTaskCount;

  /**
   * 近 5 分钟被拒绝/丢弃的任务数。拒绝会随过载结束立刻回落，瞬时值看不出来
   */
  private Long recentRejectedCount;

  /**
   * 近 5 分钟完成的任务数
   */
  private Long recentCompletedCount;

  /**
   * 近 5 分钟完成吞吐（折算为每分钟完成任务数）
   */
  private Long recentCompletedPerMin;

  /**
   * 近 5 分钟慢任务数
   */
  private Long recentSlowCount;

  /**
   * 近 5 分钟排队等待时长均值（任务从提交到开始执行的毫秒数）
   */
  private Long waitMsAvg;

  /**
   * 近 5 分钟排队等待时长峰值（毫秒）。排队是否卡住看的是这个长尾
   */
  private Long waitMsMax;

  /**
   * 慢任务判定阈值（毫秒）
   */
  private Long slowTaskThresholdMillis;

  /**
   * 运行状态：IDLE / HEALTHY / BUSY / SATURATED / REJECTING
   */
  private String state;
}
