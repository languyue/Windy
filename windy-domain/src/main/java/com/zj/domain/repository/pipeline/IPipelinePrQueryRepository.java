package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import java.util.List;

/**
 * PR发布记录只读视图。
 *
 * @author guyuelan
 */
public interface IPipelinePrQueryRepository {

  /**
   * 按PR记录ID查询
   *
   * @param prId PR记录ID
   * @return PR记录，不存在返回null
   */
  PipelinePrBO getPr(String prId);

  /**
   * 按Git平台PR定位PR记录
   *
   * @param platform Git平台
   * @param repoFullName 仓库完整名称
   * @param prNumber 平台PR编号
   * @return PR记录，不存在返回null
   */
  PipelinePrBO getPrByPlatformPr(String platform, String repoFullName, Integer prNumber);

  /**
   * 查询服务的PR记录列表
   *
   * @param serviceId 服务ID
   * @param state PR状态，为空不过滤
   * @return PR记录列表
   */
  List<PipelinePrBO> listPrsByService(String serviceId, String state);

  /**
   * 查询关联某次流水线执行的PR记录
   *
   * @param pipelineHistoryId 流水线历史ID
   * @return PR记录列表
   */
  List<PipelinePrBO> listPrsByHistoryId(String pipelineHistoryId);

  /**
   * 查询指定仓库源分支上仍处于OPEN状态的PR
   *
   * @param platform Git平台
   * @param repoFullName 仓库完整名称
   * @param sourceBranch 源分支
   * @return PR记录列表
   */
  List<PipelinePrBO> listOpenPrsByRepoAndSourceBranch(String platform, String repoFullName,
      String sourceBranch);
}
