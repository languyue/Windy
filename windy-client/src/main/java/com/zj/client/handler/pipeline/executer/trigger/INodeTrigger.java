package com.zj.client.handler.pipeline.executer.trigger;


import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.RequestContext;

import java.util.Map;

/**
 * @author guyuelan
 * @since 2022/5/25
 */
public interface INodeTrigger<T extends RequestContext> {

  ExecuteType type();

  /**
   * 触发执行节点任务
   * @param context 节点执行上下文，具体类型由 {@link RequestContext#getType()} 决定
   * @param taskNode 任务
   * */
  void triggerRun(T context, TaskNode taskNode) throws Exception;

  /**
   * 查询节点任务执行状态
   * @param refreshContext  请求刷新状态的参数
   * @param taskNode 任务详情
   * */
  QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode);

  /**
   * 节点结束状态查询（到达终态、超时或流水线停止）时回调，用于清理触发器内部暂存的查询状态
   * @param taskNode 任务详情
   * */
  default void onQueryFinished(TaskNode taskNode) {
  }

  /**
   * 构建续查上下文：节点触发成功后回传给 master 持久化，
   * client 失联后 master 可据此重建节点并只做状态查询，不重复触发执行。
   * 返回 null 表示当前节点类型不支持续查恢复
   * @param taskNode 任务详情（触发完成后，可能已填充查询所需的辅助信息）
   * */
  default Map<String, Object> queryContext(TaskNode taskNode) {
    return null;
  }
}
