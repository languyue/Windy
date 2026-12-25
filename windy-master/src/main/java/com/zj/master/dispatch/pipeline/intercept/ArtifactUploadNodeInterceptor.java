package com.zj.master.dispatch.pipeline.intercept;

import com.zj.common.entity.WindyConstants;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.ArtifactUploadContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.log.SubDispatchLogBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.vo.GenerateMavenConfigDto;
import com.zj.domain.repository.log.IDispatchLogQueryRepository;
import com.zj.domain.repository.log.ISubDispatchLogQueryRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 制品上传节点前置处理：从同一条流水线的构建节点记录中取出构建产物信息，
 * 并固定回到构建节点所在 client 执行，保证构建产物在本节点可见、无需跨节点传输。
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class ArtifactUploadNodeInterceptor implements INodeExecuteInterceptor {

  private final ISubDispatchLogQueryRepository subDispatchLogRepository;
  private final IDispatchLogQueryRepository dispatchLogRepository;
  private final INodeRecordQueryRepository nodeRecordRepository;
  private final IMicroServiceQueryRepository microServiceRepository;
  private final ISystemConfigQueryRepository systemConfigRepository;

  public ArtifactUploadNodeInterceptor(ISubDispatchLogQueryRepository subDispatchLogRepository,
                                       IDispatchLogQueryRepository dispatchLogRepository,
                                       INodeRecordQueryRepository nodeRecordRepository,
                                       IMicroServiceQueryRepository microServiceRepository,
                                       ISystemConfigQueryRepository systemConfigRepository) {
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.dispatchLogRepository = dispatchLogRepository;
    this.nodeRecordRepository = nodeRecordRepository;
    this.microServiceRepository = microServiceRepository;
    this.systemConfigRepository = systemConfigRepository;
  }

  @Override
  public int sort() {
    return 5;
  }

  @Override
  public void beforeExecute(TaskNode taskNode) {
    if (!Objects.equals(taskNode.getExecuteType(), ExecuteType.ARTIFACT.name())) {
      return;
    }
    ArtifactUploadContext uploadContext = (ArtifactUploadContext) taskNode.getRequestContext();
    List<SubDispatchLogBO> subLogs = Optional.ofNullable(
        subDispatchLogRepository.getSubLogByLogId(taskNode.getLogId()))
        .orElse(Collections.emptyList());
    Optional<SubDispatchLogBO> buildLog = subLogs.stream()
        .filter(subLog -> Objects.equals(subLog.getExecuteType(), ExecuteType.BUILD.name()))
        .findFirst();
    if (buildLog.isPresent()) {
      wrapBuildContext(buildLog.get(), uploadContext);
      //固定回到构建节点所在的 client 执行，保证构建产物在本节点可见
      taskNode.setSingleClientIp(buildLog.get().getClientIp());
      taskNode.setRequestSingle(true);
    } else {
      log.warn("artifact upload node has no build sub log, nodeId={} logId={}",
          taskNode.getNodeId(), taskNode.getLogId());
    }
    if (StringUtils.isBlank(uploadContext.getServiceName())) {
      MicroserviceBO serviceDetail = microServiceRepository.queryServiceDetail(
          taskNode.getServiceId());
      if (Objects.nonNull(serviceDetail) && Objects.nonNull(serviceDetail.getServiceConfig())) {
        uploadContext.setServiceName(serviceDetail.getServiceConfig().getAppName());
      }
    }
    GenerateMavenConfigDto mavenConfig = systemConfigRepository.getMavenConfig();
    if (Objects.nonNull(mavenConfig) && mavenConfig.checkConfig()) {
      uploadContext.setMavenUrl(mavenConfig.getMavenUrl());
      uploadContext.setMavenSnapshotUrl(mavenConfig.resolveSnapshotUrl());
      uploadContext.setMavenUser(mavenConfig.getUserName());
      uploadContext.setMavenPassword(mavenConfig.getPassword());
    }
    taskNode.setRequestContext(uploadContext);
  }

  private void wrapBuildContext(SubDispatchLogBO subDispatchLogBO,
      ArtifactUploadContext uploadContext) {
    DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLog(subDispatchLogBO.getLogId());
    if (Objects.isNull(dispatchLog)) {
      return;
    }
    String nodeId = subDispatchLogBO.getExecuteId();
    String pipelineHistoryId = dispatchLog.getSourceRecordId();
    NodeRecordBO nodeRecord = nodeRecordRepository.getRecordsByNodeIdAndHistory(pipelineHistoryId,
        nodeId);
    if (Objects.isNull(nodeRecord)) {
      return;
    }
    Map<String, Object> context = nodeRecord.getPipelineContext();
    if (Objects.isNull(context)) {
      return;
    }
    uploadContext.setPomPath(readString(context, WindyConstants.BUILD_POM_PATH));
    uploadContext.setBuildFilePath(readString(context, WindyConstants.BUILD_FILE_PATH));
    uploadContext.setVersion(readString(context, WindyConstants.BUILD_REVISION));
    uploadContext.setMavenPath(readString(context, WindyConstants.BUILD_TOOL_PATH));
    uploadContext.setServiceName(readString(context, WindyConstants.SERVICE_NAME));
  }

  private String readString(Map<String, Object> context, String key) {
    Object value = context.get(key);
    if (Objects.isNull(value)) {
      return null;
    }
    String text = String.valueOf(value);
    return StringUtils.isBlank(text) ? null : text.trim();
  }
}
