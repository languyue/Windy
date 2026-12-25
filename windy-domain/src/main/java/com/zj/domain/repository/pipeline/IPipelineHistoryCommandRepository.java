package com.zj.domain.repository.pipeline;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageSnapshot;
import java.util.List;
import com.zj.domain.repository.marker.RuntimeCommandRepository;

/**
* @author guyuelan
* @since 2023/5/15
*/
public interface IPipelineHistoryCommandRepository extends IPipelineHistoryQueryRepository, RuntimeCommandRepository {

  /**
  * 创建流水线历史
  * @param pipelineHistoryBO 历史信息
  * @return 是否成功
  */
  boolean createPipelineHistory(PipelineHistoryBO pipelineHistoryBO);

  /**
  * 更新流水线历史状态，终态时同时写入结束时间与耗时
  * @param historyId 历史ID
  * @param processStatus 状态
  * @return 是否成功
  */
  boolean updateStatus(String historyId, ProcessStatus processStatus);

  /**
  * 更新当前执行的阶段，阶段开始与结束时写入
  * @param historyId 历史ID
  * @param stageId 阶段ID
  * @return 是否成功
  */
  boolean updateCurrentStage(String historyId, String stageId);

  /**
  * 删除流水线历史
  * @param historyId 历史ID
  * @return 是否成功
  */
  /**
  * 回写执行记录的构建制品信息
  * @param historyId 历史ID
  * @param artifactId 制品ID
  * @param artifactVersion 制品版本
  * @param artifactType 制品类型
  * @param artifactDigest 制品校验和
  * @return 是否成功
  */
  boolean updateArtifact(String historyId, String artifactId, String artifactVersion,
      String artifactType, String artifactDigest);

  /**
  * 将失败/超时的流水线历史重新置为运行中，并清空结束时间与耗时
  * @param historyId 历史ID
  * @return 本次是否成功打开历史
  */
  boolean reopenForRetry(String historyId);

  /**
  * 刷新历史记录的执行阶段拓扑快照，重试按新拓扑继续执行时同步
  * @param historyId 历史ID
  * @param stageSnapshots 阶段拓扑快照
  * @return 是否成功
  */
  boolean updateStageSnapshot(String historyId, List<PipelineStageSnapshot> stageSnapshots);

  boolean deleteByHistoryId(String historyId);

  boolean deleteByPipelineId(String pipelineId);

}
