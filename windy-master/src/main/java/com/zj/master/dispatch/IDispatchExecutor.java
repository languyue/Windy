package com.zj.master.dispatch;

import com.zj.contract.model.dispatch.DispatchResult;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.domain.entity.bo.log.DispatchLogBO;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
public interface IDispatchExecutor {

  LogType type();

  /**
   * 传入的任务是否在当前实例中
   * */
  boolean isExistInJvm(DispatchLogBO taskLog);

  /**
   * 分配任务给子节点
   * @param task 任务内容
   * @param logId 分发任务的记录Id
   * @return 调度结果，拒绝时必须带上原因
   * */
  DispatchResult dispatch(DispatchTaskModel task, String logId);

  /**
   * 恢复执行任务
   * */
  boolean resume(DispatchLogBO taskLog);

  /**
   * 当前排队待执行个数，监控统计使用
   * */
  Integer getExecuteCount();

  /**
   * 当前已下发、等待回调的在途任务数，监控统计使用。
   * 共享同一份在途状态的执行器（例如任务与测试集共用 Feature 执行代理）只能由一方计数，
   * 避免重复统计；默认返回 0 表示该执行器不提供在途统计
   */
  default Integer getRunningCount() {
    return 0;
  }
}
