package com.zj.contract.model.rpc;

import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@Data
public class MasterCollectDto {

  /**
   * Client当前版本
   */
  private String version;

  /**
   * 采集的物理监控信息
   */
  private PhysicsCollect physics;

  /**
   * 分配任务正在处理的个数
   */
  private Integer taskCount;

  /**
   * 线程池运行明细。与 client 同构，master 的池里跑的是任务下发与特征处理
   */
  private ThreadPoolCollect poolCollect;
}
