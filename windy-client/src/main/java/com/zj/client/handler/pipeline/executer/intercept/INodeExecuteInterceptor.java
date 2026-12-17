package com.zj.client.handler.pipeline.executer.intercept;


import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.enums.ProcessStatus;

/**
 * @author guyuelan
 * @since 2022/5/30
 */
public interface INodeExecuteInterceptor {

  /**
   * 节点运行之前执行
   * */
  void before(TaskNode node);

  /**
   * 节点运行之后执行
   * */
  void after(TaskNode node, ProcessStatus status);
}
