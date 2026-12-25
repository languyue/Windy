package com.zj.contract.model.monitor;

import lombok.Data;

/**
 * 单个池的使用率明细。
 *
 * <p>与 {@link ClientPoolMetric} 的区别：那边是原始读数，这边是算好的结论。
 * 界面画进度条只需要 capacityPercent，不必自己再拿 active/queue/max 做除法。</p>
 *
 * <p>容量口径与 ThreadPoolExecutor 的真实行为对齐：线程与队列是两个独立的容量维度，
 * 线程利用率 = active / max，队列利用率 = queue / queueCapacity，
 * 容量使用率取两者较大值。旧口径 (active + queue) / max 会把"线程刚满、队列只用了一点"
 * 的池误判成超载，也让不同队列长度的池无法横向比较。</p>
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
   * 并发上限（maxPoolSize）
   */
  private Integer maxPoolSize;

  /**
   * 核心线程数。线程数超过 core 说明已经触发扩容
   */
  private Integer corePoolSize;

  /**
   * 队列容量，无界队列为 -1
   */
  private Integer queueCapacity;

  /**
   * 线程利用率 = active / max * 100，封顶 100
   */
  private Integer threadUtilizationPercent;

  /**
   * 核心线程利用率 = active / core * 100，不封顶：超过 100 表示线程数已扩到 core 以上
   */
  private Integer coreUtilizationPercent;

  /**
   * 队列利用率 = queue / queueCapacity * 100，封顶 100；无界队列为 -1
   */
  private Integer queueUtilizationPercent;

  /**
   * 容量使用率 = max(线程利用率, 队列利用率)，0~100。
   * 这是界面进度条的唯一分母，也是整体使用率与等级判定的来源
   */
  private Integer capacityPercent;

  /**
   * 兼容字段，与 {@link #capacityPercent} 同值。
   * 旧口径 (active + queue) / max 已废弃：队列没满时排队不代表超载
   */
  private Integer pressurePercent;

  /**
   * 是否已真实饱和：队列已满，或线程已顶满且仍有任务在排队
   */
  private Boolean saturated;

  /**
   * 是否为状态轮询池（query-loop）。轮询池的负载只影响状态回执延迟，
   * 不参与业务整体使用率、瓶颈池与等级判定，界面单独展示
   */
  private Boolean pollingPool;
}
