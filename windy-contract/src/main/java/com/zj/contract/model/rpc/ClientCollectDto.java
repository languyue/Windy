package com.zj.contract.model.rpc;

import com.zj.contract.model.monitor.ClientUsage;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class ClientCollectDto {

  /**
   * Client当前版本
   */
  private String version;

  /**
   * 采集的物理监控信息
   */
  private PhysicsCollect physics;

  /**
   * client 等待处理任务队列数
   */
  private Integer waitQuerySize;

  /**
   * 正在等待计时的节点数（WAIT 节点）。与 waitQuerySize 同级：两者都是
   * 在途但不占线程的业务节点，一个在等时间到，一个在等远端回执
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
