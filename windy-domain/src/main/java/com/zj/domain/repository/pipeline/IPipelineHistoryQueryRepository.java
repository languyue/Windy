package com.zj.domain.repository.pipeline;

import com.zj.contract.enums.ProcessStatus;
import com.zj.contract.rpc.PageSize;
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
  * 分页查询流水线历史，支持按分支模糊匹配与执行结果筛选
  * @param pipelineId 流水线ID
  * @param branch 分支模糊匹配，为空不过滤
  * @param pipelineStatus 执行结果，为空不过滤
  * @param page 页码，从1开始
  * @param size 每页数量
  * @return 分页结果
  */
  PageSize<PipelineHistoryBO> listPipelineHistories(String pipelineId, String branch,
      Integer pipelineStatus, int page, int size);

  /**
  * 获取最新的流水线历史
  * @param pipelineId 流水线ID
  * @return 历史信息
  */
  PipelineHistoryBO getLatestPipelineHistory(String pipelineId);

  /**
  * 获取旧的流水线历史
  * @param queryTime 查询时间
  * @return 历史列表
  */
  List<PipelineHistoryBO> getOldPipelineHistory(long queryTime);

}
