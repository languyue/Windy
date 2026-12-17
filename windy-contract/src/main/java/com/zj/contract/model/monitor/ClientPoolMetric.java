package com.zj.contract.model.monitor;

import lombok.Data;

/**
 * 单个线程池的运行快照。
 *
 * <p>字段全部取 ThreadPoolExecutor 的只读指标，不在这里存历史：趋势由调用方按多次快照
 * 自行拼接，服务端只保证单个快照自洽。取值为 null 的字段在报文中会被写成 0，
 * 消费方按 0 处理即可，不要据此判断"字段缺失"。</p>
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
   * 采样窗口内队列水位峰值。单次快照只能看到当下，两次拉取之间的尖峰靠这个字段暴露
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
   * 累计慢任务数（单次执行超过 20 秒）
   */
  private Long slowTaskCount;

  /**
   * 运行状态：IDLE / HEALTHY / BUSY / SATURATED / REJECTING
   */
  private String state;
}
