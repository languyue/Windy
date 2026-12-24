package com.zj.contract.model.rpc;

import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import lombok.Data;

/**
 * master 实例监控快照。
 *
 * <p>实例不可达时同样返回一条记录：reachable=false，error 说明失败原因。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class MasterCollectDto {

  /**
   * 实例 IP（来自注册中心）
   */
  private String ip;

  /**
   * 本次拉取是否成功。false 表示该实例不可达，error 为失败原因
   */
  private Boolean reachable;

  /**
   * 拉取失败原因，成功时为 null
   */
  private String error;

  /**
   * 本次拉取耗时（毫秒）
   */
  private Long elapsedMs;

  /**
   * Master 当前版本
   */
  private String version;

  /**
   * 采集的物理监控信息
   */
  private PhysicsCollect physics;

  /**
   * 正在处理与待处理的任务总数 = runningTaskCount + pendingTaskCount
   */
  private Integer taskCount;

  /**
   * 正在执行中的任务数：已下发到 client、等待回调的流水线节点 / 用例 / 生成任务
   */
  private Integer runningTaskCount;

  /**
   * 排队待下发的任务数：当前实例内存中尚未下发的后续节点 / 用例
   */
  private Integer pendingTaskCount;

  /**
   * 近 5 分钟向 client 下发任务的次数（流水线 + 用例 + 生成）
   */
  private Long recentDispatchAttempts;

  /**
   * 近 5 分钟下发失败的次数
   */
  private Long recentDispatchFailures;

  /**
   * 近 5 分钟下发平均耗时（毫秒，仅统计成功下发）
   */
  private Long recentDispatchAvgMs;

  /**
   * 失联待确认节点数：本实例在途节点中已判定 client 失联、处于恢复窗口或重发等待中的数量
   */
  private Integer lostPendingNodeCount;

  /**
   * 本实例启动以来执行的失联恢复次数（重发/只恢复轮询）
   */
  private Long lostRecoveryCount;

  /**
   * 线程池运行明细。与 client 同构，master 的池里跑的是任务下发与特征处理
   */
  private ThreadPoolCollect poolCollect;

  /**
   * 使用率结论，与 client 同一口径由服务端算好
   */
  private ClientUsage usage;
}
