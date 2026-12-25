package com.zj.domain.repository.pipeline;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;

import java.util.List;

/**
 * 环境部署记录读操作，console 查询用。
 *
 * @author guyuelan
 */
public interface IPipelineDeploymentQueryRepository {

  /**
   * 查询服务部署记录，按部署时间倒序
   *
   * @param serviceId 服务ID
   * @param stage 阶段 dev/staging/prod，为空不过滤
   * @param status 部署状态，为空不过滤
   * @return 部署记录列表
   */
  List<PipelineDeploymentBO> listDeployments(String serviceId, String stage, Integer status);

  /**
   * 查询制品关联的部署记录，按部署时间倒序
   *
   * @param artifactId 制品ID
   * @return 部署记录列表
   */
  List<PipelineDeploymentBO> getDeploymentsByArtifactId(String artifactId);

  /**
   * 查询流水线执行历史关联的部署记录，按部署时间倒序
   *
   * @param historyId 执行历史ID
   * @return 部署记录列表
   */
  List<PipelineDeploymentBO> getDeploymentsByHistoryId(String historyId);

  /**
   * 按部署记录ID查询部署记录
   *
   * @param deploymentId 部署记录ID
   * @return 部署记录，不存在返回 null
   */
  PipelineDeploymentBO getDeployment(String deploymentId);

  /**
   * 分页查询服务的部署历史，按部署时间倒序
   *
   * @param serviceId 服务ID
   * @param stage 阶段，为空不过滤
   * @param page 页码，从1开始
   * @param size 每页数量
   * @return 分页结果
   */
  PageSize<PipelineDeploymentBO> pageDeployments(String serviceId, String stage, int page, int size);
}
