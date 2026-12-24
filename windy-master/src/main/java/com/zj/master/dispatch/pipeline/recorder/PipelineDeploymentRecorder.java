package com.zj.master.dispatch.pipeline.recorder;

import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.support.enums.PipelineTriggerType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.enums.DeployStatus;
import com.zj.domain.entity.enums.PipelineType;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

/**
 * 阶段流水线部署节点终态后落库部署记录。
 *
 * <p>成功写 DEPLOYED，失败写 DEPLOY_FAIL；部署记录基于历史中的制品快照，
 * 失败尝试不会影响该阶段此前成功生效的制品</p>
 */
@Slf4j
@Component
public class PipelineDeploymentRecorder {

  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPipelineActionQueryRepository actionRepository;
  private final IPipelineHistoryQueryRepository historyRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineArtifactQueryRepository artifactRepository;
  private final IPipelineDeploymentCommandRepository deploymentRepository;
  private final UniqueIdService uniqueIdService;

  public PipelineDeploymentRecorder(IPipelineNodeQueryRepository pipelineNodeRepository,
      IPipelineActionQueryRepository actionRepository,
      IPipelineHistoryQueryRepository historyRepository,
      IPipelineQueryRepository pipelineRepository,
      IPipelineArtifactQueryRepository artifactRepository,
      IPipelineDeploymentCommandRepository deploymentRepository,
      UniqueIdService uniqueIdService) {
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.actionRepository = actionRepository;
    this.historyRepository = historyRepository;
    this.pipelineRepository = pipelineRepository;
    this.artifactRepository = artifactRepository;
    this.deploymentRepository = deploymentRepository;
    this.uniqueIdService = uniqueIdService;
  }

  public void record(NodeRecordBO nodeRecord) {
    try {
      doRecord(nodeRecord);
    } catch (Exception e) {
      log.error("record deployment error historyId={} nodeId={}", nodeRecord.getHistoryId(),
          nodeRecord.getNodeId(), e);
    }
  }

  private void doRecord(NodeRecordBO nodeRecord) {
    Integer status = nodeRecord.getStatus();
    if (Objects.isNull(status) || !ProcessStatus.isCompleteStatus(status)) {
      return;
    }
    if (!Objects.equals(ExecuteType.DEPLOY.name(), resolveExecuteType(nodeRecord.getNodeId()))) {
      return;
    }
    PipelineHistoryBO history = historyRepository.getPipelineHistory(nodeRecord.getHistoryId());
    if (Objects.isNull(history) || StringUtils.isBlank(history.getArtifactId())) {
      return;
    }
    PipelineBO pipeline = pipelineRepository.getPipeline(history.getPipelineId());
    if (Objects.isNull(pipeline) || !isStagePipeline(pipeline)) {
      return;
    }
    String stage = StringUtils.isNotBlank(pipeline.getStage())
        ? pipeline.getStage() : PipelineBO.STAGE_DEV;
    // PR发布流水线同样部署到开发环境，部署记录归入开发阶段展示
    if (PipelineBO.STAGE_PR.equals(stage)) {
      stage = PipelineBO.STAGE_DEV;
    }
    String serviceId = StringUtils.isNotBlank(history.getServiceId())
        ? history.getServiceId() : pipeline.getServiceId();
    if (StringUtils.isBlank(serviceId)) {
      log.warn("serviceId is blank, skip deployment record historyId={}", history.getHistoryId());
      return;
    }

    boolean success = Objects.equals(ProcessStatus.SUCCESS.getType(), status);
    Integer deployStatus =
        success ? DeployStatus.DEPLOYED.getType() : DeployStatus.DEPLOY_FAIL.getType();
    List<PipelineDeploymentBO> existing = deploymentRepository
        .getDeploymentsByHistoryId(history.getHistoryId());
    boolean recorded = existing.stream()
        .anyMatch(item -> Objects.equals(item.getStatus(), deployStatus));
    if (recorded) {
      return;
    }
    if (success && Objects.equals(PipelineTriggerType.ROLLBACK.getType(),
        history.getTriggerType())) {
      List<PipelineDeploymentBO> deployedList = deploymentRepository.listDeployments(serviceId,
          stage, DeployStatus.DEPLOYED.getType());
      deployedList.forEach(item -> deploymentRepository.updateDeploymentStatus(
          item.getDeploymentId(), DeployStatus.ROLLED_BACK.getType()));
      log.info("rollback deployment, mark {} previous deployed records rolled back historyId={}",
          deployedList.size(), history.getHistoryId());
    }

    PipelineArtifactBO artifact = artifactRepository.getArtifact(history.getArtifactId());
    long now = System.currentTimeMillis();
    PipelineDeploymentBO deployment = new PipelineDeploymentBO();
    deployment.setDeploymentId(uniqueIdService.getUniqueId());
    deployment.setServiceId(serviceId);
    deployment.setStage(stage);
    deployment.setArtifactId(history.getArtifactId());
    deployment.setArtifactVersion(StringUtils.defaultIfBlank(history.getArtifactVersion(),
        Objects.nonNull(artifact) ? artifact.getVersion() : null));
    deployment.setArtifactType(StringUtils.defaultIfBlank(history.getArtifactType(),
        Objects.nonNull(artifact) ? artifact.getType() : null));
    deployment.setArtifactDigest(StringUtils.defaultIfBlank(history.getArtifactDigest(),
        Objects.nonNull(artifact) ? artifact.getDigest() : null));
    deployment.setStatus(deployStatus);
    deployment.setDeployTime(now);
    deployment.setOperator(StringUtils.isNotBlank(history.getExecutor())
        ? history.getExecutor() : "system");
    deployment.setHistoryId(history.getHistoryId());
    deployment.setCreateTime(now);
    deployment.setUpdateTime(now);
    deploymentRepository.saveDeployment(deployment);
    log.info("record deployment historyId={} stage={} status={} artifactId={}",
        history.getHistoryId(), stage, deployStatus, history.getArtifactId());
  }

  private boolean isStagePipeline(PipelineBO pipeline) {
    return PipelineBO.SCOPE_SYSTEM.equals(pipeline.getScope())
        || PipelineBO.STAGE_STAGING.equals(pipeline.getStage())
        || PipelineBO.STAGE_PROD.equals(pipeline.getStage())
        || Objects.equals(PipelineType.STAGE.getType(), pipeline.getPipelineType());
  }

  private String resolveExecuteType(String nodeId) {
    if (StringUtils.isBlank(nodeId)) {
      return null;
    }
    PipelineNodeBO node = pipelineNodeRepository.getPipelineNode(nodeId);
    if (Objects.isNull(node) || Objects.isNull(node.getConfigDetail())) {
      return null;
    }
    ConfigDetail configDetail = node.getConfigDetail();
    if (StringUtils.isBlank(configDetail.getActionId())) {
      return null;
    }
    PipelineActionBO action = actionRepository.getAction(configDetail.getActionId());
    return Objects.isNull(action) ? null : action.getExecuteType();
  }
}
