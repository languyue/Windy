package com.zj.contract.model.rpc;

import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import lombok.Data;

/**
 * client 实例监控快照。
 *
 * <p>实例不可达时同样返回一条记录：reachable=false，error 说明失败原因，
 * 不影响同批其他节点的数据落盘，界面据此画出"不可达"占位而不是静默消失。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ClientCollectDto {

  /**
   * 实例 IP（来自注册中心，不可达占位时仅此字段与可达性字段有值）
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
   * Client当前版本
   */
  private String version;

  /**
   * 采集的物理监控信息
   */
  private PhysicsCollect physics;

  /**
   * 等待状态回执的节点数（DelayQueue 中的 RUNNING 节点，含 WAIT 节点）
   */
  private Integer waitQuerySize;

  /**
   * 正在等待计时的节点数（WAIT 节点），是 waitQuerySize 的子集
   */
  private Integer waitNodeSize;

  /**
   * 线程池运行明细。物理监控里的 threads 只是一个进程总数，看不到是哪个池在堆积，
   * 这里按池拆开，界面直接用这份数据渲染
   */
  private ThreadPoolCollect poolCollect;

  /**
   * 使用率结论。百分比与等级由 client 端算好，界面直接展示；
   * 池指标采集失败时为 null，表示监控不可用而不是使用率为 0
   */
  private ClientUsage usage;
}
