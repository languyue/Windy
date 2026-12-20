package com.zj.master.dispatch.pipeline.recorder;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.event.EnvironmentDeployEvent;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.rpc.IConsoleInvoker;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.service.EnvironmentPortBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.service.IEnvironmentPortQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 部署节点终态后向 console 回报环境部署结果。
 *
 * <p>已部署应用、部署记录、兜底视图同步都属于 console 的环境管理规则，
 * master 只负责把「哪个服务部署到了哪个环境、结果如何」投递过去，由 console 自行更新。</p>
 */
@Slf4j
@Component
public class EnvironmentDeployRecorder {

  private static final int MESSAGE_MAX_LENGTH = 500;

  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPipelineActionQueryRepository actionRepository;
  private final IPipelineHistoryQueryRepository historyRepository;
  private final IPipelineQueryRepository pipelineRepository;
  private final IEnvironmentPortQueryRepository portRepository;
  private final IMicroServiceQueryRepository microServiceRepository;
  private final IConsoleInvoker consoleInvoker;

  public EnvironmentDeployRecorder(IPipelineNodeQueryRepository pipelineNodeRepository,
      IPipelineActionQueryRepository actionRepository,
      IPipelineHistoryQueryRepository historyRepository,
      IPipelineQueryRepository pipelineRepository,
      IEnvironmentPortQueryRepository portRepository,
      IMicroServiceQueryRepository microServiceRepository,
      IConsoleInvoker consoleInvoker) {
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.actionRepository = actionRepository;
    this.historyRepository = historyRepository;
    this.pipelineRepository = pipelineRepository;
    this.portRepository = portRepository;
    this.microServiceRepository = microServiceRepository;
    this.consoleInvoker = consoleInvoker;
  }

  public void record(NodeRecordBO nodeRecord) {
    try {
      doRecord(nodeRecord);
    } catch (Exception e) {
      log.error("record environment deploy error historyId={} nodeId={}",
          nodeRecord.getHistoryId(), nodeRecord.getNodeId(), e);
    }
  }

  private void doRecord(NodeRecordBO nodeRecord) {
    Integer status = nodeRecord.getStatus();
    if (Objects.isNull(status) || !ProcessStatus.isCompleteStatus(status)) {
      return;
    }
    PipelineNodeBO node = pipelineNodeRepository.getPipelineNode(nodeRecord.getNodeId());
    if (Objects.isNull(node) || Objects.isNull(node.getConfigDetail())) {
      return;
    }
    if (!Objects.equals(ExecuteType.DEPLOY.name(), resolveExecuteType(node.getConfigDetail()))) {
      return;
    }
    String envId = resolveParam(node.getConfigDetail(), "envId");
    if (StringUtils.isBlank(envId)) {
      return;
    }
    PipelineHistoryBO history = historyRepository.getPipelineHistory(nodeRecord.getHistoryId());
    String serviceId = Objects.nonNull(history) ? history.getServiceId() : null;
    if (StringUtils.isBlank(serviceId) && Objects.nonNull(history)) {
      PipelineBO pipeline = pipelineRepository.getPipeline(history.getPipelineId());
      serviceId = Objects.nonNull(pipeline) ? pipeline.getServiceId() : null;
    }
    if (StringUtils.isBlank(serviceId)) {
      log.warn("serviceId is blank, skip environment deploy callback historyId={}",
          nodeRecord.getHistoryId());
      return;
    }

    boolean success = Objects.equals(ProcessStatus.SUCCESS.getType(), status);
    EnvironmentDeployEvent event = new EnvironmentDeployEvent();
    event.setEnvId(envId);
    event.setHistoryId(nodeRecord.getHistoryId());
    event.setServiceId(serviceId);
    event.setServiceName(resolveServiceName(serviceId));
    event.setVersion(Objects.nonNull(history) ? history.getArtifactVersion() : null);
    event.setSuccess(success);
    event.setDeployTime(System.currentTimeMillis());
    event.setPort(resolvePort(envId, serviceId));
    event.setMessage(resolveMessage(nodeRecord, success));
    boolean delivered = consoleInvoker.notifyEnvironmentDeploy(event);
    log.info("environment deploy event envId={} serviceId={} success={} delivered={}",
        envId, serviceId, success, delivered);
  }

  private String resolveExecuteType(ConfigDetail configDetail) {
    if (StringUtils.isBlank(configDetail.getActionId())) {
      return null;
    }
    PipelineActionBO action = actionRepository.getAction(configDetail.getActionId());
    return Objects.isNull(action) ? null : action.getExecuteType();
  }

  private String resolveParam(ConfigDetail configDetail, String key) {
    Map<String, Object> paramList = configDetail.getParamList();
    if (Objects.isNull(paramList)) {
      return null;
    }
    Object value = paramList.get(key);
    if (Objects.isNull(value)) {
      return null;
    }
    String text = String.valueOf(value).trim();
    return StringUtils.isBlank(text) ? null : text;
  }

  private String resolveServiceName(String serviceId) {
    try {
      MicroserviceBO microservice = microServiceRepository.queryServiceDetail(serviceId);
      if (Objects.nonNull(microservice) && StringUtils.isNotBlank(microservice.getServiceName())) {
        return microservice.getServiceName();
      }
    } catch (Exception e) {
      log.warn("query microservice for environment deploy failed serviceId={} message={}",
          serviceId, e.getMessage());
    }
    return null;
  }

  private Integer resolvePort(String envId, String serviceId) {
    EnvironmentPortBO port = portRepository.getPort(envId, serviceId);
    return Objects.nonNull(port) ? port.getPort() : null;
  }

  private String resolveMessage(NodeRecordBO nodeRecord, boolean success) {
    if (success) {
      return "部署成功";
    }
    List<String> result = nodeRecord.getResult();
    if (Objects.isNull(result) || result.isEmpty()) {
      return "部署失败";
    }
    StringBuilder builder = new StringBuilder();
    for (String item : result) {
      if (StringUtils.isBlank(item)) {
        continue;
      }
      if (builder.length() > 0) {
        builder.append("; ");
      }
      builder.append(item.trim());
    }
    String message = builder.length() == 0 ? "部署失败" : builder.toString();
    if (message.length() > MESSAGE_MAX_LENGTH) {
      message = message.substring(message.length() - MESSAGE_MAX_LENGTH);
    }
    return message;
  }
}
