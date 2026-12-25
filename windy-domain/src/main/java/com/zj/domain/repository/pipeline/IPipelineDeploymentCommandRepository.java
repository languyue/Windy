package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.domain.repository.marker.RuntimeCommandRepository;

/**
 * 环境部署记录写操作，唯一写 owner 是 windy-master。
 *
 * @author guyuelan
 */
public interface IPipelineDeploymentCommandRepository extends IPipelineDeploymentQueryRepository,
    RuntimeCommandRepository {

  /**
   * 保存部署记录
   *
   * @param deployment 部署记录
   * @return 是否成功
   */
  boolean saveDeployment(PipelineDeploymentBO deployment);

  /**
   * 更新部署状态
   *
   * @param deploymentId 部署记录ID
   * @param status 部署状态 1已部署 2部署中 3部署失败 4已回滚
   * @return 是否成功
   */
  boolean updateDeploymentStatus(String deploymentId, Integer status);

  /**
   * 删除部署记录
   *
   * @param deploymentId 部署记录ID
   * @return 是否成功
   */
  boolean deleteDeployment(String deploymentId);
}
