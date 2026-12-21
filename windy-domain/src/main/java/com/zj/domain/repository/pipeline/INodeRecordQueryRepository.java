package com.zj.domain.repository.pipeline;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import java.util.List;

/**
* @author guyuelan
* @since 2023/5/15
*/
public interface INodeRecordQueryRepository {

  /**
  * 获取节点执行记录
  * @param pipelineHistoryId 流水线历史ID
  * @return 节点记录列表
  */
  List<NodeRecordBO> getRecordsByHistoryId(String pipelineHistoryId);

  /**
  * 批量获取多条流水线历史的节点执行记录摘要，只包含进度聚合所需字段
  * @param pipelineHistoryIds 流水线历史ID列表
  * @return 节点记录列表
  */
  List<NodeRecordBO> listRecordsByHistoryIds(List<String> pipelineHistoryIds);

  /**
  * 获取节点执行记录
  * @param nodeRecordId 记录ID
  * @return 节点记录
  */
  NodeRecordBO getRecordById(String nodeRecordId);

  /**
  * 获取流水线节点执行记录
  * @param pipelineHistoryId 流水线历史ID
  * @param nodeId 节点ID
  * @return 节点记录
  */
  NodeRecordBO getRecordsByNodeIdAndHistory(String pipelineHistoryId, String nodeId);

  /**
  * 查询时间范围内的节点执行记录
  * @param startTime 开始时间（含）
  * @param endTime 结束时间（不含）
  * @return 节点记录列表
  */
  List<NodeRecordBO> listNodeRecordsBetween(long startTime, long endTime);

}
