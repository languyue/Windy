package com.zj.master.dispatch.pipeline;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.support.ActionRequestAssembler;
import com.zj.contract.support.PlaceholderResolver;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.PipelineTriggerType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestMetrics;
import com.zj.common.digest.Module;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.OAuth2TokenFetcher;
import com.zj.common.utils.SecretCipher;
import com.zj.common.utils.TraceUtils;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.PipelineDispatchResult;
import com.zj.contract.model.pipeline.PipelineConfig;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.log.SubDispatchLogBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.IActionEnvQueryRepository;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineArtifactQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.master.dispatch.IDispatchExecutor;
import com.zj.master.dispatch.pipeline.builder.RefreshContextBuilder;
import com.zj.master.dispatch.pipeline.builder.RequestContextBuilder;
import com.zj.contract.model.pipeline.node.NodeConfig;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.RequestContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.master.entity.vo.ActionDetail;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Slf4j
@Component
public class PipelineDispatch implements IDispatchExecutor {

  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
  private final IPipelineActionQueryRepository pipelineActionRepository;
  private final UniqueIdService uniqueIdService;
  private final PipelineExecuteProxy pipelineExecuteProxy;
  private final ISubDispatchLogCommandRepository subDispatchLogRepository;
  private final IDispatchLogCommandRepository dispatchLogRepository;
  private final IBindBranchQueryRepository bindBranchRepository;
  private final IPipelineArtifactQueryRepository artifactRepository;
  private final INodeRecordCommandRepository nodeRecordRepository;
  private final PipelineStageSnapshotBuilder stageSnapshotBuilder;
  private final IActionEnvQueryRepository actionEnvQueryRepository;

  public PipelineDispatch(IPipelineQueryRepository pipelineRepository,
                          IPipelineNodeQueryRepository pipelineNodeRepository,
                          IPipelineHistoryCommandRepository pipelineHistoryRepository,
                          IPipelineActionQueryRepository pipelineActionRepository, UniqueIdService uniqueIdService,
                          PipelineExecuteProxy pipelineExecuteProxy, ISubDispatchLogCommandRepository subDispatchLogRepository,
                          IDispatchLogCommandRepository dispatchLogRepository, IBindBranchQueryRepository bindBranchRepository,
                          IPipelineArtifactQueryRepository artifactRepository,
                          INodeRecordCommandRepository nodeRecordRepository,
                          PipelineStageSnapshotBuilder stageSnapshotBuilder,
                          IActionEnvQueryRepository actionEnvQueryRepository) {
    this.pipelineRepository = pipelineRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.pipelineActionRepository = pipelineActionRepository;
    this.uniqueIdService = uniqueIdService;
    this.pipelineExecuteProxy = pipelineExecuteProxy;
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.dispatchLogRepository = dispatchLogRepository;
    this.bindBranchRepository = bindBranchRepository;
    this.artifactRepository = artifactRepository;
    this.nodeRecordRepository = nodeRecordRepository;
    this.stageSnapshotBuilder = stageSnapshotBuilder;
    this.actionEnvQueryRepository = actionEnvQueryRepository;
  }

  @Override
  public LogType type() {
    return LogType.PIPELINE;
  }

  @Override
  public boolean isExistInJvm(DispatchLogBO taskLog) {
    return pipelineExecuteProxy.isExitTask(taskLog.getSourceRecordId());
  }

  @Override
  public PipelineDispatchResult dispatch(DispatchTaskModel task, String logId) {
    String pipelineId = task.firstSourceId();
    AccessSpec spec = AccessSpec.of(Module.PIPELINE, "pipeline.execute.start")
        .actor(DigestContext.SYSTEM_ACTOR, DigestContext.SYSTEM_ACTOR)
        .subject("pipeline", pipelineId, task.getSourceName());
    return DigestAccess.execute(spec, context -> doDispatch(task, logId));
  }

  private PipelineDispatchResult doDispatch(DispatchTaskModel task, String logId) {
    String pipelineId = task.firstSourceId();
    PipelineBO pipeline = pipelineRepository.getPipeline(pipelineId);
    if (Objects.isNull(pipeline)) {
      log.info("can not find pipeline name={} pipelineId={}", task.getSourceName(),
          pipelineId);
      return PipelineDispatchResult.rejected("找不到流水线");
    }

    List<PipelineNodeBO> pipelineNodes = pipelineNodeRepository.getPipelineNodes(
        pipeline.getPipelineId());
    if (CollectionUtils.isEmpty(pipelineNodes)) {
      log.info("can not find pipeline nodes name={} pipelineId={}", task.getSourceName(),
          pipelineId);
      return PipelineDispatchResult.rejected("流水线没有可执行的节点");
    }

    String serviceId = StringUtils.isNotBlank(task.getServiceId())
        ? task.getServiceId() : pipeline.getServiceId();
    PipelineArtifactBO artifact = resolveRunArtifact(task);
    if (StringUtils.isNotBlank(task.getArtifactId()) && Objects.isNull(artifact)) {
      log.info("can not find artifact artifactId={} pipelineId={}", task.getArtifactId(),
          pipelineId);
      return PipelineDispatchResult.rejected("制品不存在");
    }
    String historyId = uniqueIdService.getUniqueId();
    String runBranch = resolveRunBranch(pipeline.getPipelineId(), task.getBranch(), artifact);
    DigestContext digestContext = DigestContextHolder.current();
    if (Objects.nonNull(digestContext)) {
      digestContext.bizKey("historyId:" + historyId);
      digestContext.attr("branch", runBranch);
    }
    saveHistory(pipeline, historyId, task, runBranch, serviceId, artifact);
    log.info("start run pipeline={} name={} historyId={} branch={} serviceId={}", pipelineId,
        task.getSourceName(), historyId, runBranch, serviceId);

    dispatchLogRepository.updateLogSourceRecord(logId, historyId);

    PipelineTask pipelineTask = new PipelineTask();
    pipelineTask.setPipelineId(pipeline.getPipelineId());
    pipelineTask.setHistoryId(historyId);
    pipelineTask.setLogId(logId);

    List<TaskNode> taskNodeList = pipelineNodes.stream()
        .sorted(Comparator.comparing(PipelineNodeBO::getSortOrder))
        .map(node -> buildTaskNode(node, historyId, serviceId, runBranch,
            task.getParamList(), task.getPrId()))
        .filter(Objects::nonNull)
        .collect(Collectors.toList());

    DigestMetrics.set("node_count", taskNodeList.size());
    if (CollectionUtils.isEmpty(taskNodeList)) {
      //所有节点的action都找不到，没有任何可执行内容，必须收尾而不是留一条永远RUNNING的历史
      log.warn("pipeline has no executable node, pipelineId={} historyId={}",
          pipeline.getPipelineId(), historyId);
      closeFinishedPipeline(logId, historyId, Collections.emptyList());
      return PipelineDispatchResult.accepted(historyId);
    }

    pipelineTask.addAll(taskNodeList);
    //子任务日志只记真正参与执行的节点，action已丢失的节点不能建成永久RUNNING
    createSubTaskLog(taskNodeList, pipelineTask.getLogId());
    pipelineExecuteProxy.runTask(pipelineTask);
    return PipelineDispatchResult.accepted(historyId);
  }

  private void createSubTaskLog(List<TaskNode> taskNodeList, String logId) {
    List<SubDispatchLogBO> logList = taskNodeList.stream().map(taskNode -> {
      SubDispatchLogBO subTaskLog = new SubDispatchLogBO();
      subTaskLog.setSubTaskId(uniqueIdService.getUniqueId());
      subTaskLog.setSubTaskName(taskNode.getName());
      subTaskLog.setLogId(logId);
      subTaskLog.setExecuteId(taskNode.getNodeId());
      subTaskLog.setExecuteType(taskNode.getExecuteType());
      subTaskLog.setStatus(ProcessStatus.RUNNING.getType());
      long dateNow = System.currentTimeMillis();
      subTaskLog.setCreateTime(dateNow);
      subTaskLog.setUpdateTime(dateNow);
      return subTaskLog;
    }).collect(Collectors.toList());
    subDispatchLogRepository.batchSaveLogs(logList);
  }

  private void saveHistory(PipelineBO pipeline, String historyId, DispatchTaskModel task,
      String branch, String serviceId, PipelineArtifactBO artifact) {
    PipelineHistoryBO pipelineHistory = new PipelineHistoryBO();
    pipelineHistory.setHistoryId(historyId);
    pipelineHistory.setPipelineId(pipeline.getPipelineId());
    pipelineHistory.setPipelineName(pipeline.getPipelineName());
    pipelineHistory.setScope(pipeline.getScope());
    pipelineHistory.setStage(pipeline.getStage());
    pipelineHistory.setServiceId(serviceId);
    pipelineHistory.setPipelineStatus(ProcessStatus.RUNNING.getType());
    pipelineHistory.setPipelineConfig(buildRunConfig(task));
    //执行时的阶段编排快照，后续编排变更不影响该历史的进度与阶段流程展示
    pipelineHistory.setStageSnapshots(stageSnapshotBuilder.build(pipeline.getPipelineId()));
    long currentTime = System.currentTimeMillis();
    pipelineHistory.setCreateTime(currentTime);
    pipelineHistory.setUpdateTime(currentTime);
    pipelineHistory.setStartTime(currentTime);
    //指定分支优先，未指定时沿用流水线原有绑定关系
    pipelineHistory.setBranch(branch);
    pipelineHistory.setTriggerType(Objects.isNull(task) || Objects.isNull(task.getTriggerType())
        ? PipelineTriggerType.MANUAL.getType() : task.getTriggerType());
    if (Objects.nonNull(task)) {
      pipelineHistory.setPrId(task.getPrId());
      pipelineHistory.setExecutor(StringUtils.isNotBlank(task.getUser()) ? task.getUser() : null);
    }
    if (Objects.nonNull(artifact)) {
      //制品运行的提交信息与分支都以制品快照为准，保证历史可追溯
      pipelineHistory.setArtifactId(artifact.getArtifactId());
      pipelineHistory.setArtifactVersion(artifact.getVersion());
      pipelineHistory.setArtifactType(artifact.getType());
      pipelineHistory.setArtifactDigest(artifact.getDigest());
      pipelineHistory.setCommitId(artifact.getCommitId());
      pipelineHistory.setCommitUser(artifact.getCommitUser());
      pipelineHistory.setCommitMessage(artifact.getCommitMessage());
    } else if (Objects.nonNull(task)) {
      pipelineHistory.setCommitId(task.getCommitId());
      pipelineHistory.setCommitUser(task.getCommitUser());
      pipelineHistory.setCommitMessage(task.getCommitMessage());
    }
    pipelineHistoryRepository.createPipelineHistory(pipelineHistory);
  }

  /**
   * 记录本次运行参数的快照，失败重试时按原取值继续执行，避免运行参数丢失
   */
  private PipelineConfig buildRunConfig(DispatchTaskModel task) {
    if (Objects.isNull(task) || MapUtils.isEmpty(task.getParamList())) {
      return null;
    }
    PipelineConfig pipelineConfig = new PipelineConfig();
    pipelineConfig.setParamList(new HashMap<>(task.getParamList()));
    return pipelineConfig;
  }

  private PipelineArtifactBO resolveRunArtifact(DispatchTaskModel task) {
    if (StringUtils.isBlank(task.getArtifactId())) {
      return null;
    }
    return artifactRepository.getArtifact(task.getArtifactId());
  }

  private String resolveRunBranch(String pipelineId, String specifiedBranch,
      PipelineArtifactBO artifact) {
    if (Objects.nonNull(artifact)) {
      //制品运行的 branch 来自制品快照，历史 branch 为 NOT NULL，空值写空串
      return StringUtils.defaultString(artifact.getBranch());
    }
    if (StringUtils.isNotBlank(specifiedBranch)) {
      return specifiedBranch;
    }
    BindBranchBO bindBranch = bindBranchRepository.getPipelineBindBranch(pipelineId);
    //只有发布类流水线强制绑定分支，未绑定属正常状态，分支留空即可，不能让整条流水线跑不起来
    return Objects.isNull(bindBranch) ? null : bindBranch.getGitBranch();
  }


  private TaskNode buildTaskNode(PipelineNodeBO pipelineNode, String historyId, String serviceId,
      String branch, Map<String, Object> runParamList, String prId) {
    log.info("start build taskNode nodeId={} nodeName={} historyId={} serviceId={}",
        pipelineNode.getNodeId(), pipelineNode.getNodeName(), historyId, serviceId);
    TaskNode taskNode = new TaskNode();
    taskNode.setNodeId(pipelineNode.getNodeId());
    taskNode.setName(pipelineNode.getNodeName());
    taskNode.setExecuteTime(System.currentTimeMillis());
    taskNode.setHistoryId(historyId);
    taskNode.setServiceId(serviceId);
    taskNode.setStageId(pipelineNode.getStageId());
    taskNode.setBranch(branch);
    taskNode.setParallel(Boolean.TRUE.equals(pipelineNode.getParallel()));
    taskNode.setPrId(prId);
    //派发时刻的调用链 traceId 随 TaskNode 下发，client 异步链路上靠它恢复
    taskNode.setTraceId(TraceUtils.getTraceId());

    ConfigDetail configDetail = pipelineNode.getConfigDetail();
    //本次运行的参数覆盖只作用于构建上下文，不回写流水线配置
    if (MapUtils.isNotEmpty(runParamList)) {
      Map<String, Object> paramList = new HashMap<>(
          Optional.ofNullable(configDetail.getParamList()).orElse(Collections.emptyMap()));
      paramList.putAll(runParamList);
      configDetail.setParamList(paramList);
    }
    PipelineActionBO action = pipelineActionRepository.getAction(configDetail.getActionId());
    if (Objects.isNull(action)) {
      return null;
    }
    taskNode.setExecuteType(action.getExecuteType());

    ActionDetail actionDetail = new ActionDetail(configDetail, action);
    prepareActionEnv(actionDetail, action);
    RequestContext requestContext = RequestContextBuilder.createContext(actionDetail);
    requestContext.setPipelineId(pipelineNode.getPipelineId());
    taskNode.setRequestContext(requestContext);

    RefreshContext refreshContext = RefreshContextBuilder.createContext(actionDetail);
    taskNode.setRefreshContext(refreshContext);

    NodeConfig nodeConfig = new NodeConfig();
    taskNode.setNodeConfig(nodeConfig);
    return taskNode;
  }

  /**
   * v2 定义：解析调用环境（节点参数 envId 可覆盖 Action 绑定环境），加载解密后的环境变量与 oauth2 令牌
   */
  private void prepareActionEnv(ActionDetail actionDetail, PipelineActionBO action) {
    ActionDefinition definition = action.getDefinition();
    if (Objects.isNull(definition)) {
      return;
    }
    ConfigDetail configDetail = actionDetail.getConfigDetail();
    Map<String, Object> paramList = Objects.isNull(configDetail) ? null : configDetail.getParamList();
    Object nodeEnvId = Objects.isNull(paramList) ? null : paramList.get("envId");
    String envId = Objects.nonNull(nodeEnvId) && StringUtils.isNotBlank(String.valueOf(nodeEnvId))
        ? String.valueOf(nodeEnvId).trim() : StringUtils.trimToEmpty(definition.getEnvId());
    if (StringUtils.isBlank(envId)) {
      log.warn("action definition missing envId actionId={}", action.getActionId());
      return;
    }
    definition.setEnvId(envId);
    Map<String, String> envValues = loadActionEnvValues(envId);
    actionDetail.setEnvValues(envValues);
    actionDetail.setOauthToken(resolveOauthToken(definition, envValues));
  }

  private Map<String, String> loadActionEnvValues(String envId) {
    Map<String, String> envValues = new LinkedHashMap<>();
    List<ActionEnvVarBO> variables = actionEnvQueryRepository.getVariables(envId);
    if (CollectionUtils.isEmpty(variables)) {
      return envValues;
    }
    for (ActionEnvVarBO variable : variables) {
      if (Objects.isNull(variable) || StringUtils.isBlank(variable.getVarKey())) {
        continue;
      }
      String value = Objects.equals(variable.getIsSecret(), 1)
          ? SecretCipher.decrypt(variable.getVarValue()) : variable.getVarValue();
      envValues.put(variable.getVarKey().trim(), value == null ? "" : value);
    }
    return envValues;
  }

  private String resolveOauthToken(ActionDefinition definition, Map<String, String> envValues) {
    ActionDefinition.RequestConfig request = definition.getRequest();
    if (Objects.isNull(request) || Objects.isNull(request.getAuth())) {
      return null;
    }
    String authType = StringUtils.trimToEmpty(request.getAuthType()).toLowerCase(Locale.ROOT);
    if (!"oauth2".equals(authType)) {
      return null;
    }
    try {
      ActionDefinition.AuthConfig auth = request.getAuth();
      Map<String, Object> variables = ActionRequestAssembler.resolveVariables(definition,
          Collections.emptyMap(), envValues);
      String tokenUrl = PlaceholderResolver.resolve(auth.getOauthTokenUrl(), variables);
      String clientId = PlaceholderResolver.resolve(auth.getOauthClientId(), variables);
      String clientSecret = PlaceholderResolver.resolve(auth.getOauthClientSecret(), variables);
      String scope = PlaceholderResolver.resolve(auth.getOauthScope(), variables);
      return OAuth2TokenFetcher.fetchToken(tokenUrl, clientId, clientSecret, scope);
    } catch (Exception e) {
      log.warn("resolve oauth2 token failed envId={} error={}", definition.getEnvId(), e.getMessage());
      return null;
    }
  }

  /**
   * 重试失败的流水线：保留已成功节点，从失败节点开始按原顺序继续执行未成功的节点
   */
  public boolean retry(String historyId) {
    if (StringUtils.isBlank(historyId)) {
      return false;
    }
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    if (Objects.isNull(history)) {
      log.info("retry pipeline history not found historyId={}", historyId);
      return false;
    }
    if (!isRetryableStatus(history.getPipelineStatus())) {
      log.info("pipeline history status not retryable historyId={} status={}", historyId,
          history.getPipelineStatus());
      return false;
    }
    PipelineBO pipeline = pipelineRepository.getPipeline(history.getPipelineId());
    if (Objects.isNull(pipeline)) {
      log.info("retry pipeline not found pipelineId={} historyId={}", history.getPipelineId(),
          historyId);
      return false;
    }
    List<PipelineNodeBO> pipelineNodes = pipelineNodeRepository.getPipelineNodes(
        pipeline.getPipelineId());
    if (CollectionUtils.isEmpty(pipelineNodes)) {
      log.info("retry pipeline has no nodes pipelineId={} historyId={}", pipeline.getPipelineId(),
          historyId);
      return false;
    }
    DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLogBySourceRecordId(historyId);
    if (Objects.isNull(dispatchLog)) {
      log.info("retry pipeline has no dispatch log historyId={}", historyId);
      return false;
    }

    //已成功（含忽略失败）的节点保持不动，失败节点与后续未执行节点重新执行
    Map<String, NodeRecordBO> recordMap = nodeRecordRepository.getRecordsByHistoryId(historyId)
        .stream().filter(record -> StringUtils.isNotBlank(record.getNodeId()))
        .collect(Collectors.toMap(NodeRecordBO::getNodeId, record -> record,
            (oldValue, newValue) -> newValue));
    List<PipelineNodeBO> retryNodes = pipelineNodes.stream().filter(node -> {
      NodeRecordBO record = recordMap.get(node.getNodeId());
      return Objects.isNull(record) || !isSuccessStatus(record.getStatus());
    }).sorted(Comparator.comparing(PipelineNodeBO::getSortOrder)).collect(Collectors.toList());
    if (CollectionUtils.isEmpty(retryNodes)) {
      log.info("retry pipeline has no node need run historyId={}", historyId);
      return false;
    }

    String serviceId = StringUtils.isNotBlank(history.getServiceId())
        ? history.getServiceId() : pipeline.getServiceId();
    PipelineConfig runConfig = history.getPipelineConfig();
    Map<String, Object> runParamList = Objects.isNull(runConfig) ? null : runConfig.getParamList();
    List<TaskNode> taskNodeList = retryNodes.stream()
        .map(node -> buildTaskNode(node, historyId, serviceId, history.getBranch(), runParamList,
            history.getPrId()))
        .filter(Objects::nonNull).collect(Collectors.toList());
    if (CollectionUtils.isEmpty(taskNodeList)) {
      log.info("retry pipeline has no executable node historyId={}", historyId);
      return false;
    }

    //状态条件更新保证并发重试只有一个请求能重新打开历史
    if (!pipelineHistoryRepository.reopenForRetry(historyId)) {
      log.info("pipeline history already reopened historyId={}", historyId);
      return false;
    }
    //重试按当前编排继续执行，阶段快照同步刷新为本次重试的拓扑
    pipelineHistoryRepository.updateStageSnapshot(historyId,
        stageSnapshotBuilder.build(pipeline.getPipelineId()));
    dispatchLogRepository.updateLogStatus(dispatchLog.getLogId(), ProcessStatus.RUNNING.getType());

    List<String> retryNodeIds = retryNodes.stream().map(PipelineNodeBO::getNodeId)
        .collect(Collectors.toList());
    nodeRecordRepository.deleteRecordByHistoryAndNodeIds(historyId, retryNodeIds);

    List<SubDispatchLogBO> subLogs = subDispatchLogRepository.getSubLogByLogId(
        dispatchLog.getLogId());
    Set<String> existNodeIds = subLogs.stream().map(SubDispatchLogBO::getExecuteId)
        .collect(Collectors.toSet());
    List<TaskNode> createLogNodes = new ArrayList<>();
    taskNodeList.forEach(taskNode -> {
      if (existNodeIds.contains(taskNode.getNodeId())) {
        subDispatchLogRepository.updateLogStatus(dispatchLog.getLogId(), taskNode.getNodeId(),
            ProcessStatus.RUNNING.getType());
      } else {
        createLogNodes.add(taskNode);
      }
    });
    if (CollectionUtils.isNotEmpty(createLogNodes)) {
      createSubTaskLog(createLogNodes, dispatchLog.getLogId());
    }

    PipelineTask pipelineTask = new PipelineTask();
    pipelineTask.setPipelineId(pipeline.getPipelineId());
    pipelineTask.setHistoryId(historyId);
    pipelineTask.setLogId(dispatchLog.getLogId());
    pipelineTask.addAll(taskNodeList);
    try {
      pipelineExecuteProxy.runTask(pipelineTask);
    } catch (RuntimeException e) {
      log.error("retry pipeline dispatch error historyId={}", historyId, e);
      pipelineHistoryRepository.updateStatus(historyId, ProcessStatus.FAIL);
      dispatchLogRepository.updateLogStatus(dispatchLog.getLogId(), ProcessStatus.FAIL.getType());
      return false;
    }
    log.info("retry pipeline historyId={} pipelineId={} nodeCount={}", historyId,
        pipeline.getPipelineId(), taskNodeList.size());
    return true;
  }

  private boolean isRetryableStatus(Integer status) {
    return Objects.equals(status, ProcessStatus.FAIL.getType())
        || Objects.equals(status, ProcessStatus.TIMEOUT.getType());
  }

  private boolean isSuccessStatus(Integer status) {
    return Objects.equals(status, ProcessStatus.SUCCESS.getType())
        || Objects.equals(status, ProcessStatus.IGNORE_FAIL.getType());
  }

  @Override
  public boolean resume(DispatchLogBO dispatchLog) {
    if (CollectionUtils.isEmpty(dispatchLog.getSourceIds())) {
      log.info("resume task has no source id, logId={}", dispatchLog.getLogId());
      return false;
    }
    String pipelineId = dispatchLog.getSourceIds().get(0);
    PipelineBO pipeline = pipelineRepository.getPipeline(pipelineId);
    if (Objects.isNull(pipeline)) {
      log.info("resume task not find pipeline name={} pipelineId={}", dispatchLog.getSourceName(),
          pipelineId);
      return false;
    }

    List<PipelineNodeBO> pipelineNodes = pipelineNodeRepository.getPipelineNodes(
        pipeline.getPipelineId());
    if (CollectionUtils.isEmpty(pipelineNodes)) {
      log.info("can not find pipeline nodes name={} pipelineId={}", dispatchLog.getSourceName(),
          pipelineId);
      return false;
    }

    PipelineTask pipelineTask = new PipelineTask();
    pipelineTask.setPipelineId(pipeline.getPipelineId());
    pipelineTask.setLogId(dispatchLog.getLogId());
    if (StringUtils.isBlank(dispatchLog.getSourceRecordId())) {
      String newHistoryId = uniqueIdService.getUniqueId();
      saveHistory(pipeline, newHistoryId, null, resolveRunBranch(pipelineId, null, null),
          pipeline.getServiceId(), null);
      dispatchLog.setSourceRecordId(newHistoryId);
    }
    String historyId = dispatchLog.getSourceRecordId();
    pipelineTask.setHistoryId(historyId);
    //重跑沿用原历史的运行分支，避免在流水线绑定变更后跑错分支
    PipelineHistoryBO resumeHistory = pipelineHistoryRepository.getPipelineHistory(historyId);
    String resumeBranch = Objects.isNull(resumeHistory) ? resolveRunBranch(pipelineId, null, null)
        : resumeHistory.getBranch();
    String resumeServiceId = Objects.nonNull(resumeHistory)
        && StringUtils.isNotBlank(resumeHistory.getServiceId())
        ? resumeHistory.getServiceId() : pipeline.getServiceId();
    PipelineConfig resumeConfig = Objects.isNull(resumeHistory) ? null
        : resumeHistory.getPipelineConfig();
    Map<String, Object> resumeParamList = Objects.isNull(resumeConfig) ? null
        : resumeConfig.getParamList();

    //过滤掉已经执行完成的任务；找不到任何子任务日志说明还没跑过节点，需要全量重跑
    List<SubDispatchLogBO> subLogs = subDispatchLogRepository.getSubLogByLogId(
        dispatchLog.getLogId());
    List<String> unCompleteNodeIds = subLogs.stream()
        .filter(subTask -> !ProcessStatus.isCompleteStatus(subTask.getStatus()))
        .map(SubDispatchLogBO::getExecuteId).collect(Collectors.toList());
    List<PipelineNodeBO> runNodes = CollectionUtils.isEmpty(subLogs) ? pipelineNodes
        : pipelineNodes.stream().filter(node -> unCompleteNodeIds.contains(node.getNodeId()))
            .collect(Collectors.toList());
    //repository没有默认排序，重建时的节点顺序必须与首次调度一致
    List<TaskNode> taskNodeList = runNodes.stream()
        .sorted(Comparator.comparing(PipelineNodeBO::getSortOrder))
        .map(node -> buildTaskNode(node, historyId, resumeServiceId, resumeBranch,
            resumeParamList, Objects.nonNull(resumeHistory) ? resumeHistory.getPrId() : null))
        .filter(Objects::nonNull)
        .collect(Collectors.toList());

    if (CollectionUtils.isEmpty(taskNodeList)) {
      //没有任何可重跑的节点，不能交给执行器空跑：空任务同样会占住pipelineTaskMap，
      //之后isExitTask恒为true，这条日志连下次重建的机会都会失去
      log.info("resume pipeline has no node to run, logId={} historyId={} subLogSize={}",
          dispatchLog.getLogId(), historyId, subLogs.size());
      closeFinishedPipeline(dispatchLog.getLogId(), historyId, subLogs);
      return true;
    }

    pipelineTask.addAll(taskNodeList);
    if (CollectionUtils.isEmpty(subLogs)) {
      //如果找不到子任务执行记录，那么就需要重新创建，且只对真正执行的节点建
      createSubTaskLog(taskNodeList, dispatchLog.getLogId());
    }
    pipelineExecuteProxy.runTask(pipelineTask);
    return true;
  }

  /**
   * 没有节点可重跑时直接把历史与日志推到终态
   * 常见于节点已全部执行完、但状态收尾之前进程挂掉；这种状态下空跑会让流水线永久停在RUNNING
   * 结束监听器不重放，避免崩溃恢复时重复发通知
   * */
  private void closeFinishedPipeline(String logId, String historyId, List<SubDispatchLogBO> subLogs) {
    boolean allSuccess = CollectionUtils.isNotEmpty(subLogs) && subLogs.stream()
        .allMatch(subLog -> Objects.equals(subLog.getStatus(), ProcessStatus.SUCCESS.getType()));
    ProcessStatus finalStatus = allSuccess ? ProcessStatus.SUCCESS : ProcessStatus.FAIL;
    log.warn("close pipeline history without executing, historyId={} status={} subLogSize={}",
        historyId, finalStatus, subLogs.size());
    pipelineHistoryRepository.updateStatus(historyId, finalStatus);
    dispatchLogRepository.updateLogStatus(logId, finalStatus.getType());
  }

  @Override
  public Integer getExecuteCount() {
    return pipelineExecuteProxy.getTaskSize();
  }

  @Override
  public Integer getRunningCount() {
    return pipelineExecuteProxy.getRunningNodeCount();
  }
}
