package com.zj.domain.repository.pipeline;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import java.util.List;

/**
* @author guyuelan
* @since 2023/5/15
*/
public interface IPipelineHistoryQueryRepository {

  /**
  * 根据历史ID获取详情
  * @param historyId 历史ID
  * @return 历史信息
  */
  PipelineHistoryBO getPipelineHistory(String historyId);

  /**
  * 查询流水线历史记录列表
  * @param pipelineId 流水线ID
  * @return 历史记录列表
  */
  List<PipelineHistoryBO> listPipelineHistories(String pipelineId);

  /**
  * 分页查询流水线历史，支持按执行归属服务、分支、制品版本与执行结果筛选
  * @param pipelineId 流水线ID
  * @param serviceId 执行归属的服务ID，为空不过滤
  * @param branch 分支模糊匹配，为空不过滤
  * @param pipelineStatus 执行结果，为空不过滤
  * @param artifactVersion 制品版本模糊匹配，为空不过滤
  * @param page 页码，从1开始
  * @param size 每页数量
  * @return 分页结果
  */
  PageSize<PipelineHistoryBO> listPipelineHistories(String pipelineId, String serviceId,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size);

  /**
  * 分页查询某服务某阶段下的全部执行历史（不限定单条流水线）
  * @param serviceId 执行归属的服务ID
  * @param stage 阶段 dev/staging/prod，为空不过滤
  * @param branch 分支模糊匹配，为空不过滤
  * @param pipelineStatus 执行结果，为空不过滤
  * @param artifactVersion 制品版本模糊匹配，为空不过滤
  * @param page 页码，从1开始
  * @param size 每页数量
  * @return 分页结果
  */
  PageSize<PipelineHistoryBO> listHistoriesByServiceStage(String serviceId, String stage,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size);

  /**
  * 获取最新的流水线历史
  * @param pipelineId 流水线ID
  * @return 历史信息
  */
  PipelineHistoryBO getLatestPipelineHistory(String pipelineId);

  /**
  * 获取最新流水线历史，带执行归属服务过滤
  * @param pipelineId 流水线ID
  * @param serviceId 执行归属的服务ID，为空不过滤
  * @return 历史信息
  */
  PipelineHistoryBO getLatestPipelineHistory(String pipelineId, String serviceId);

  /**
  * 获取旧的流水线历史
  * @param queryTime 查询时间
  * @return 历史列表
  */
  List<PipelineHistoryBO> getOldPipelineHistory(long queryTime);

  /**
  * 查询时间范围内的流水线历史
  * @param startTime 开始时间（含）
  * @param endTime 结束时间（不含）
  * @return 历史列表
  */
  List<PipelineHistoryBO> listHistoriesBetween(long startTime, long endTime);

}
