package com.zj.pipeline.service;

import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.domain.entity.enums.DeployStatus;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 不可变制品查询与阶段部署记录。
 *
 * <p>制品的写入由 master 在构建节点完成，console 只读查询；
 * 部署记录每个阶段只保留最近一次成功部署作为当前生效制品。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PipelineArtifactService {

  private final IPipelineArtifactQueryRepository artifactRepository;
  private final IPipelineDeploymentQueryRepository deploymentRepository;
  private final IMasterCommand masterCommand;

  public PipelineArtifactService(IPipelineArtifactQueryRepository artifactRepository,
                                 IPipelineDeploymentQueryRepository deploymentRepository,
                                 IMasterCommand masterCommand) {
    this.artifactRepository = artifactRepository;
    this.deploymentRepository = deploymentRepository;
    this.masterCommand = masterCommand;
  }

  public PageSize<PipelineArtifactBO> listArtifacts(String serviceId, String version, String type,
      Integer status, int page, int size) {
    return artifactRepository.listArtifacts(serviceId, version, type, status, page, size);
  }

  /**
   * 制品详情：附带该制品的所有部署记录
   */
  public PipelineArtifactBO getArtifactDetail(String artifactId) {
    PipelineArtifactBO artifact = artifactRepository.getArtifact(artifactId);
    if (Objects.isNull(artifact)) {
      log.info("can not find artifact={}", artifactId);
      throw new ApiException(ErrorCode.NOT_FOUND_ARTIFACT);
    }
    artifact.setDeployments(deploymentRepository.getDeploymentsByArtifactId(artifactId));
    return artifact;
  }

  /**
   * 部署历史分页：按部署时间倒序，stage 为空返回全部阶段
   */
  public PageSize<PipelineDeploymentBO> listDeploymentHistories(String serviceId, String stage,
      int page, int size) {
    return deploymentRepository.pageDeployments(serviceId, stage, page, size);
  }

  /**
   * 服务各阶段当前生效的部署：只取状态为已部署的记录，每个阶段返回最近一条
   */
  public List<PipelineDeploymentBO> getCurrentDeployments(String serviceId, String stage) {
    List<PipelineDeploymentBO> deployments = deploymentRepository.listDeployments(serviceId,
        stage, DeployStatus.DEPLOYED.getType());
    Map<String, PipelineDeploymentBO> latestByStage = new LinkedHashMap<>();
    deployments.forEach(deployment ->
        latestByStage.putIfAbsent(deployment.getStage(), deployment));
    return new ArrayList<>(latestByStage.values());
  }

  /**
   * 删除部署记录：仅允许删除当前阶段非生效的历史记录，当前生效记录不可删除
   */
  public boolean deleteDeployment(String serviceId, String deploymentId) {
    PipelineDeploymentBO deployment = deploymentRepository.getDeployment(deploymentId);
    if (Objects.isNull(deployment) || !Objects.equals(serviceId, deployment.getServiceId())) {
      throw new ApiException(ErrorCode.NOT_FOUND_DEPLOYMENT);
    }
    boolean current = deploymentRepository
        .listDeployments(serviceId, deployment.getStage(), DeployStatus.DEPLOYED.getType())
        .stream()
        .findFirst()
        .map(item -> Objects.equals(item.getDeploymentId(), deploymentId))
        .orElse(false);
    if (current) {
      throw new ApiException(ErrorCode.CURRENT_DEPLOYMENT_UNDELETABLE);
    }
    return masterCommand.deleteDeployment(deploymentId);
  }
}
