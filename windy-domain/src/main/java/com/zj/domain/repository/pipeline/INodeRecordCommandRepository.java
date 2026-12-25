package com.zj.domain.repository.pipeline;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import java.util.List;
import com.zj.domain.repository.marker.RuntimeCommandRepository;

/**
* @author guyuelan
* @since 2023/5/15
*/
public interface INodeRecordCommandRepository extends INodeRecordQueryRepository, RuntimeCommandRepository {

  /**
  * 保存节点执行记录
  * @param nodeRecord 节点记录
  * @return 是否成功
  */
  boolean saveNodeRecord(NodeRecordBO nodeRecord);

  /**
  * 更新节点执行记录
  * @param nodeRecord 节点记录
  * @return 是否成功
  */
  boolean updateNodeRecord(NodeRecordBO nodeRecord);

  /**
  * 更新节点执行记录
  * @param recordId 记录ID
  * @param status 状态
  * @param messageList 消息列表
  * @return 是否成功
  */
  boolean updateNodeRecordStatus(String recordId, Integer status, List<String> messageList);

  /**
  * 更新节点执行记录状态
  * @param historyId 历史ID
  * @param stop 状态
  */
  void updateRunningNodeStatus(String historyId, ProcessStatus stop);

  /**
  * 按 (historyId, nodeId) 唯一键重置节点记录：切换为新 recordId、重置状态并清空旧结果与上下文。
  * 用于失联恢复重发时复用同一行记录，避免新 recordId 插入触发唯一键冲突
  * @param historyId 流水线历史ID
  * @param nodeId 节点ID
  * @param recordId 新的记录ID
  * @param status 新状态
  * @return 是否成功
  */
  boolean resetNodeRecord(String historyId, String nodeId, String recordId, Integer status);

  /**
  * 删除流水线节点执行记录
  * @param historyId 流水线历史ID
  * @return 是否成功
  */
  boolean deleteRecordByHistoryId(String historyId);

  /**
  * 删除指定历史下指定节点的执行记录
  * @param historyId 流水线历史ID
  * @param nodeIds 节点ID列表
  * @return 是否成功
  */
  boolean deleteRecordByHistoryAndNodeIds(String historyId, List<String> nodeIds);

  /**
  * 删除流水线节点执行记录
  * @param nodeIds 节点ID列表
  * @return 是否成功
  */
  boolean deleteRecordByNodeId(List<String> nodeIds);

}
