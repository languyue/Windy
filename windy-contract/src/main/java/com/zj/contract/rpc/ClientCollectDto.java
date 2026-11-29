package com.zj.contract.rpc;

import com.zj.contract.monitor.PhysicsCollect;
import com.zj.contract.monitor.ThreadPoolCollect;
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
   * 线程池运行明细。物理监控里的 threads 只是一个进程总数，看不到是哪个池在堆积，
   * 这里按池拆开，界面直接用这份数据渲染
   */
  private ThreadPoolCollect poolCollect;
}
