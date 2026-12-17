package com.zj.contract.model.monitor;

import lombok.Data;

/**
 * 单个业务池的使用率明细。
 *
 * <p>与 {@link ClientPoolMetric} 的区别：那边是原始读数，这边是算好的结论。
 * 界面画进度条只需要 pressurePercent，不必自己再拿 active/queue/max 做除法。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class PoolUsage {

  /**
   * 池标识，取线程名前缀
   */
  private String name;

  /**
   * 正在执行任务的线程数
   */
  private Integer activeCount;

  /**
   * 当前排队任务数
   */
  private Integer queueSize;

  /**
   * 并发上限（maxPoolSize），压力的分母
   */
  private Integer maxPoolSize;

  /**
   * 压力百分比 =（执行中 + 排队）/ 并发上限 * 100。
   *
   * <p>不做封顶：超过 100 表示积压深度已经超过池的并发能力，
   * 数值本身就是超载倍数（如 233 表示积压是并发上限的 2.33 倍）。</p>
   */
  private Integer pressurePercent;

  /**
   * 压力是否已达到或超过 100%
   */
  private Boolean saturated;
}
