package com.zj.master.dispatch.pipeline;

import com.zj.contract.model.pipeline.node.TaskNode;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import lombok.Data;
import org.apache.commons.collections4.CollectionUtils;

/**
 * 标记队列用来将同一个流水线的任务打标并放到一起
 * 这样就可以根据流水线的顺序与节点的并行属性调度执行
 * @author guyuelan
 * @since 2023/5/9
 */
@Data
public class PipelineTask {

  /**
   * 流水线历史记录Id
   * */
  private String historyId;

  /**
   * 流线Id
   * */
  private String pipelineId;

  /**
   * 流水线对应的git地址
   * */
  private String gitUrl;

  /**
   * master节点执行记录的Id，恢复奔溃任务时使用
   * */
  private String logId;

  private LinkedBlockingQueue<TaskNode> taskNodes;

  /**
   * 是否已终止（任一节点失败或流水线被停止），终止后不再下发后续节点
   */
  private volatile boolean terminated;

  /**
   * 已下发过的节点Id
   */
  private Set<String> dispatchedNodeIds = ConcurrentHashMap.newKeySet();

  /**
   * 已进入终态的节点Id
   */
  private Set<String> completedNodeIds = ConcurrentHashMap.newKeySet();

  public void addAll(List<TaskNode> taskNodes){
    if (CollectionUtils.isEmpty(this.taskNodes)){
      this.taskNodes = new LinkedBlockingQueue<>();
    }

    this.taskNodes.addAll(taskNodes);
  }

  /**
   * 标记节点已下发，返回true表示本次是首次下发
   */
  public boolean markDispatched(String nodeId) {
    return nodeId != null && dispatchedNodeIds.add(nodeId);
  }

  public boolean isDispatched(String nodeId) {
    return nodeId != null && dispatchedNodeIds.contains(nodeId);
  }

  /**
   * 标记节点进入终态，返回true表示本次是首次完成
   */
  public boolean markCompleted(String nodeId) {
    return nodeId != null && completedNodeIds.add(nodeId);
  }

  public boolean isCompleted(String nodeId) {
    return nodeId != null && completedNodeIds.contains(nodeId);
  }

  /**
   * 剩余未下发的节点数量
   */
  public int remainingCount() {
    if (CollectionUtils.isEmpty(taskNodes)) {
      return 0;
    }
    return (int) taskNodes.stream().filter(node -> !isDispatched(node.getNodeId())).count();
  }
}
