package com.zj.master.dispatch.pipeline.intercept;

import com.zj.contract.model.pipeline.node.TaskNode;

/**
 * 每个子节点运行之前的拦截器
 *
 * @author guyuelan
 * @since 2023/6/15
 */
public interface INodeExecuteInterceptor {

  int sort();

  void beforeExecute(TaskNode taskNode);
}
