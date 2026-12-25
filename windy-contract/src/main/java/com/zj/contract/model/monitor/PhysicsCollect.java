package com.zj.contract.model.monitor;

import lombok.Data;

import java.util.List;

/**
 * 实例物理监控信息。
 *
 * <p>cpu 为进程 CPU 占用（相对全部可用核），已在 JVM 侧做过 -1 防护；
 * 同时保留核数、整机 CPU 与负载均值，避免"核多时进程 CPU 看起来很低"的误判。
 * 字节字段单位为 byte，进程重启/容器重建时 heapMaxBytes 可能为 -1（未定义上限）。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class PhysicsCollect {

  private String ip;

  /**
   * 进程 CPU 使用率（百分比字符串，如 "12.34%"），相对全部可用核
   */
  private String cpu;

  /**
   * 整机 CPU 使用率（百分比字符串），JVM 无法获取时为 "0.00%"
   */
  private String systemCpu;

  /**
   * 系统负载均值，Linux 为 "1m / 5m / 15m"，其他平台为单值或 "—"
   */
  private String loadAverage;

  /**
   * 可用 CPU 核数，用于理解进程 CPU 百分比的分母
   */
  private Integer cpuCores;

  /**
   * 堆内存使用率（百分比字符串）
   */
  private String heap;

  /**
   * 堆已用字节数
   */
  private Long heapUsedBytes;

  /**
   * 堆已提交字节数
   */
  private Long heapCommittedBytes;

  /**
   * 堆最大字节数，-1 表示未定义上限
   */
  private Long heapMaxBytes;

  /**
   * 非堆已用字节数
   */
  private Long nonHeapUsedBytes;

  /**
   * Metaspace 已用字节数，JVM 无 Metaspace 池时为 null
   */
  private Long metaspaceUsedBytes;

  /**
   * 进程已运行秒数
   */
  private Long uptimeSeconds;

  /**
   * 工作目录所在磁盘使用率（百分比字符串），无法获取时为 "—"
   */
  private String disk;

  private Integer threads;

  private List<GarbageHistory> histories;

  /**
   * 采集时间戳（毫秒）
   */
  private Long collectEpochMs;

  @Data
  public static class GarbageHistory {

    private String collector;

    private Long collectCount;

    private String collectTime;

    /**
     * 距上次采集折算的每分钟 GC 次数增量，首次采集或无法计算时为 0
     */
    private Long recentCountPerMin;

    /**
     * 距上次采集折算的每分钟 GC 耗时增量（毫秒），首次采集或无法计算时为 0
     */
    private Long recentTimeMsPerMin;
  }
}
