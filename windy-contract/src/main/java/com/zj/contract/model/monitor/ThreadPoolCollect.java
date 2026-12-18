package com.zj.contract.model.monitor;

import java.util.List;
import lombok.Data;

/**
 * 进程级线程视图：JVM 线程总量与实际受管线程池的明细。
 *
 * <p>jvmThreadCount 与 managedThreadCount 的差就是没有经过 WindyThreadPool 的线程
 * （Tomcat 工作线程、GC、事件循环等）。它们不归池配置管，但同样吃进程资源，
 * 界面需要把这两类分开显示，否则"线程数偏高"会被误判成业务池开太多。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ThreadPoolCollect {

  /**
   * JVM 当前线程总数
   */
  private Integer jvmThreadCount;

  /**
   * JVM 启动以来的峰值线程数
   */
  private Integer peakThreadCount;

  /**
   * JVM 累计创建过的线程数
   */
  private Long totalStartedThreadCount;

  /**
   * 守护线程数
   */
  private Integer daemonThreadCount;

  /**
   * 死锁线程数。只在可检测到死锁线程时非 0，用于排查池线程互相等待
   */
  private Integer deadlockedThreadCount;

  /**
   * 所有受管线程池的线程数之和
   */
  private Integer managedThreadCount;

  /**
   * 采集时间，格式 yyyy-MM-dd HH:mm:ss（实例本地时区）
   */
  private String collectTime;

  /**
   * 采集时间戳（毫秒），用于跨节点对齐与判断数据新鲜度，不受时区影响
   */
  private Long collectEpochMs;

  /**
   * 各池明细
   */
  private List<ClientPoolMetric> pools;
}
