package com.zj.master.dispatch.pipeline.recorder;

import com.zj.common.entity.WindyConstants;
import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.enums.ArtifactStatus;
import com.zj.domain.entity.enums.ArtifactType;
import com.zj.domain.repository.pipeline.ICodeChangeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Objects;

/**
 * 制品上传节点成功后归档不可变制品并回写执行历史。
 *
 * <p>挂点在节点状态流转之前，保证后续节点与收尾逻辑可读到制品信息；
 * 同一执行历史只归档一份制品，重复通知直接跳过</p>
 */
@Slf4j
@Component
public class PipelineArtifactRecorder {

  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPipelineActionQueryRepository actionRepository;
  private final IPipelineHistoryCommandRepository historyRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineArtifactCommandRepository artifactRepository;
  private final ICodeChangeQueryRepository codeChangeRepository;
  private final UniqueIdService uniqueIdService;

  public PipelineArtifactRecorder(IPipelineNodeQueryRepository pipelineNodeRepository,
      IPipelineActionQueryRepository actionRepository,
      IPipelineHistoryCommandRepository historyRepository,
      IPipelineQueryRepository pipelineRepository,
      IPipelineArtifactCommandRepository artifactRepository,
      ICodeChangeQueryRepository codeChangeRepository, UniqueIdService uniqueIdService) {
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.actionRepository = actionRepository;
    this.historyRepository = historyRepository;
    this.pipelineRepository = pipelineRepository;
    this.artifactRepository = artifactRepository;
    this.codeChangeRepository = codeChangeRepository;
    this.uniqueIdService = uniqueIdService;
  }

  public void record(NodeRecordBO nodeRecord) {
    try {
      doRecord(nodeRecord);
    } catch (Exception e) {
      log.error("record artifact error historyId={} nodeId={}", nodeRecord.getHistoryId(),
          nodeRecord.getNodeId(), e);
    }
  }

  private void doRecord(NodeRecordBO nodeRecord) {
    if (!Objects.equals(ProcessStatus.SUCCESS.getType(), nodeRecord.getStatus())) {
      return;
    }
    if (!Objects.equals(ExecuteType.ARTIFACT.name(), resolveExecuteType(nodeRecord.getNodeId()))) {
      return;
    }
    Map<String, Object> context = nodeRecord.getPipelineContext();
    if (Objects.isNull(context)) {
      return;
    }
    String version = readString(context, WindyConstants.ARTIFACT_VERSION);
    String digest = readString(context, WindyConstants.ARTIFACT_DIGEST);
    String repoUrl = readString(context, WindyConstants.ARTIFACT_REPO_URL);
    if (StringUtils.isBlank(version) || StringUtils.isBlank(digest)
        || StringUtils.isBlank(repoUrl)) {
      log.info("artifact upload node has no artifact metadata, skip archive historyId={}",
          nodeRecord.getHistoryId());
      return;
    }
    PipelineHistoryBO history = historyRepository.getPipelineHistory(nodeRecord.getHistoryId());
    if (Objects.isNull(history)) {
      log.warn("history not found, skip artifact archive historyId={}",
          nodeRecord.getHistoryId());
      return;
    }
    if (StringUtils.isNotBlank(history.getArtifactId())) {
      return;
    }
    PipelineBO pipeline = pipelineRepository.getPipeline(history.getPipelineId());
    String serviceId = StringUtils.isNotBlank(history.getServiceId())
        ? history.getServiceId()
        : Objects.nonNull(pipeline) ? pipeline.getServiceId() : null;
    if (StringUtils.isBlank(serviceId)) {
      log.warn("serviceId is blank, skip artifact archive historyId={}", history.getHistoryId());
      return;
    }

    long now = System.currentTimeMillis();
    PipelineArtifactBO artifact = new PipelineArtifactBO();
    artifact.setArtifactId(uniqueIdService.getUniqueId());
    artifact.setServiceId(serviceId);
    artifact.setVersion(version);
    artifact.setType(StringUtils.defaultIfBlank(
        readString(context, WindyConstants.ARTIFACT_TYPE), ArtifactType.JAR.getType()));
    artifact.setDigest(digest);
    artifact.setSize(readSize(context.get(WindyConstants.ARTIFACT_SIZE)));
    artifact.setRepoUrl(repoUrl);
    artifact.setFilePath(readString(context, WindyConstants.ARTIFACT_FILE_PATH));
    artifact.setCommitId(history.getCommitId());
    artifact.setCommitUser(history.getCommitUser());
    artifact.setCommitMessage(history.getCommitMessage());
    artifact.setBranch(history.getBranch());
    artifact.setPipelineId(history.getPipelineId());
    artifact.setPipelineName(StringUtils.defaultIfBlank(history.getPipelineName(),
        Objects.nonNull(pipeline) ? pipeline.getPipelineName() : null));
    artifact.setHistoryId(history.getHistoryId());
    fillChangeSnapshot(artifact, serviceId, history.getBranch());
    artifact.setStatus(ArtifactStatus.AVAILABLE.getType());
    artifact.setCreateTime(now);
    artifact.setUpdateTime(now);
    boolean saved = artifactRepository.saveArtifact(artifact);
    if (!saved) {
      log.error("save artifact failed historyId={}", history.getHistoryId());
      return;
    }
    historyRepository.updateArtifact(history.getHistoryId(), artifact.getArtifactId(),
        artifact.getVersion(), artifact.getType(), artifact.getDigest());
    log.info("archive artifact success historyId={} artifactId={} version={}",
        history.getHistoryId(), artifact.getArtifactId(), artifact.getVersion());
  }

  private void fillChangeSnapshot(PipelineArtifactBO artifact, String serviceId, String branch) {
    if (StringUtils.isBlank(serviceId) || StringUtils.isBlank(branch)) {
      return;
    }
    CodeChangeBO codeChange = codeChangeRepository.getByServiceAndBranch(serviceId, branch);
    if (Objects.isNull(codeChange)) {
      return;
    }
    artifact.setChangeId(codeChange.getChangeId());
    artifact.setChangeName(codeChange.getChangeName());
    artifact.setRelationType(Objects.nonNull(codeChange.getRelationType())
        ? String.valueOf(codeChange.getRelationType()) : null);
    artifact.setRelationId(codeChange.getRelationId());
    artifact.setRelationName(codeChange.getRelationName());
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

  private String readString(Map<String, Object> context, String key) {
    Object value = context.get(key);
    if (Objects.isNull(value)) {
      return null;
    }
    String text = String.valueOf(value);
    return StringUtils.isBlank(text) ? null : text.trim();
  }

  private Long readSize(Object value) {
    if (Objects.isNull(value)) {
      return null;
    }
    if (value instanceof Number) {
      return ((Number) value).longValue();
    }
    try {
      return Long.parseLong(String.valueOf(value).trim());
    } catch (NumberFormatException e) {
      return null;
    }
  }
}
