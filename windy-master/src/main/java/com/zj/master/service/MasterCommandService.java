package com.zj.master.service;

import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.command.ApproveCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.model.rpc.command.TaskRecordCommand;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.pipeline.ApprovalRequestBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.feature.IFeatureHistoryCommandRepository;
import com.zj.domain.repository.feature.ITaskRecordCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.master.dispatch.listener.InternalEvent;
import com.zj.master.dispatch.listener.InternalEventFactory;
import com.zj.master.dispatch.pipeline.PipelineDispatch;
import com.zj.master.dispatch.pipeline.PipelineExecuteProxy;
import com.zj.master.dispatch.pipeline.PipelineStageSnapshotBuilder;
import com.zj.master.entity.enums.EventType;
import com.zj.domain.repository.pipeline.IApprovalRequestCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.service.IEnvironmentPortCommandRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 运行态域的命令门面。
 *
 * console 需要改变运行态表时全部经过这里，一张表只有一个进程能写的不变量因此在 master 侧收口。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class MasterCommandService {

  private final INodeRecordCommandRepository nodeRecordRepository;
  private final IApprovalRequestCommandRepository approvalRequestRepository;
  private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
  private final ITaskRecordCommandRepository taskRecordRepository;
  private final IFeatureHistoryCommandRepository featureHistoryRepository;
  private final IUserQueryRepository userRepository;
  private final UniqueIdService uniqueIdService;
  private final PipelineDispatch pipelineDispatch;
  private final IEnvironmentPortCommandRepository environmentPortRepository;
  private final PipelineStageSnapshotBuilder stageSnapshotBuilder;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IPipelineActionQueryRepository actionRepository;
  private final ISubDispatchLogCommandRepository subDispatchLogRepository;
  private final IDispatchLogCommandRepository dispatchLogRepository;
  private final PipelineExecuteProxy pipelineExecuteProxy;
  private final IPipelineDeploymentCommandRepository deploymentRepository;

  public MasterCommandService(INodeRecordCommandRepository nodeRecordRepository,
      IApprovalRequestCommandRepository approvalRequestRepository,
      IPipelineHistoryCommandRepository pipelineHistoryRepository,
      ITaskRecordCommandRepository taskRecordRepository,
      IFeatureHistoryCommandRepository featureHistoryRepository,
      IUserQueryRepository userRepository,
      UniqueIdService uniqueIdService,
      PipelineDispatch pipelineDispatch,
      IEnvironmentPortCommandRepository environmentPortRepository,
      PipelineStageSnapshotBuilder stageSnapshotBuilder,
      IPipelineNodeQueryRepository pipelineNodeRepository,
      IPipelineActionQueryRepository actionRepository,
      ISubDispatchLogCommandRepository subDispatchLogRepository,
      IDispatchLogCommandRepository dispatchLogRepository,
      PipelineExecuteProxy pipelineExecuteProxy,
      IPipelineDeploymentCommandRepository deploymentRepository) {
    this.nodeRecordRepository = nodeRecordRepository;
    this.approvalRequestRepository = approvalRequestRepository;
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.taskRecordRepository = taskRecordRepository;
    this.featureHistoryRepository = featureHistoryRepository;
    this.userRepository = userRepository;
    this.uniqueIdService = uniqueIdService;
    this.pipelineDispatch = pipelineDispatch;
    this.environmentPortRepository = environmentPortRepository;
    this.stageSnapshotBuilder = stageSnapshotBuilder;
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.actionRepository = actionRepository;
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.dispatchLogRepository = dispatchLogRepository;
    this.pipelineExecuteProxy = pipelineExecuteProxy;
    this.deploymentRepository = deploymentRepository;
  }

  /**
   * 审批结论先落成可审计的工单，再由 master 推进节点状态，node_record 不会被两个进程同时改写。
   */
  @Transactional
  public boolean approveNode(ApproveCommand command) {
    if (Objects.isNull(command) || Objects.isNull(command.getRecordId())) {
      log.info("approve command has no recordId, ignore");
      return false;
    }

    ApprovalRequestBO approvalRequest = new ApprovalRequestBO();
    approvalRequest.setRequestId(uniqueIdService.getUniqueId());
    approvalRequest.setRecordId(command.getRecordId());
    approvalRequest.setNodeId(command.getNodeId());
    approvalRequest.setHistoryId(command.getHistoryId());
    approvalRequest.setApprover(command.getApprover());
    approvalRequest.setApproveStatus(command.getStatus());
    approvalRequest.setComment(command.getComment());
    boolean submitWork = approvalRequestRepository.submitApproval(approvalRequest);

    List<String> messageList = Collections.singletonList(Objects.toString(command.getComment(), ""));
    boolean updateStatus = nodeRecordRepository.updateNodeRecordStatus(command.getRecordId(),
        command.getStatus(), messageList);
    log.info("approve node recordId={} workOrder={} status={}", command.getRecordId(), submitWork, updateStatus);
    return updateStatus;
  }

  public String createPipelineHistory(PipelineHistoryCommand command) {
    if (Objects.isNull(command) || Objects.isNull(command.getPipelineId())) {
      return "";
    }

    String historyId = uniqueIdService.getUniqueId();
    PipelineHistoryBO pipelineHistory = new PipelineHistoryBO();
    pipelineHistory.setHistoryId(historyId);
    pipelineHistory.setPipelineId(command.getPipelineId());
    pipelineHistory.setServiceId(command.getServiceId());
    pipelineHistory.setScope(command.getScope());
    pipelineHistory.setStage(command.getStage());
    pipelineHistory.setPipelineName(command.getPipelineName());
    pipelineHistory.setBranch(command.getBranch());
    pipelineHistory.setPipelineConfig(command.getPipelineConfig());
    pipelineHistory.setPipelineStatus(command.getPipelineStatus());
    pipelineHistory.setStageSnapshots(stageSnapshotBuilder.build(command.getPipelineId()));
    return pipelineHistoryRepository.createPipelineHistory(pipelineHistory) ? historyId : "";
  }

  /**
   * 临时批量执行的 task_record 由 master 创建，master 侧推进状态时依赖这一行存在
   */
  public String createTaskRecord(TaskRecordCommand command) {
    if (Objects.isNull(command) || Objects.isNull(command.getTestCaseId())) {
      return "";
    }

    String recordId = uniqueIdService.getUniqueId();
    TaskRecordBO taskRecord = new TaskRecordBO();
    taskRecord.setRecordId(recordId);
    taskRecord.setTriggerId(command.getTriggerId());
    taskRecord.setType(command.getType());
    taskRecord.setTaskConfig(ContractJson.write(command.getTaskConfig()));
    taskRecord.setTestCaseId(command.getTestCaseId());
    taskRecord.setTaskName(command.getTaskName());
    taskRecord.setStatus(command.getStatus());
    taskRecord.setUserId(command.getUserId());
    taskRecord.setPercent(0);
    taskRecord.setCreateTime(System.currentTimeMillis());
    taskRecord.setUpdateTime(System.currentTimeMillis());
    Optional.ofNullable(command.getUserId()).ifPresent(userId -> {
      UserBO user = userRepository.getUserByUserId(userId);
      if (Objects.nonNull(user)) {
        taskRecord.setExecuteUser(Optional.ofNullable(user.getNickName()).orElseGet(user::getUserName));
      }
    });
    return taskRecordRepository.save(taskRecord) ? recordId : "";
  }

  public boolean retryPipelineHistory(String historyId) {
    if (Objects.isNull(historyId) || historyId.trim().isEmpty()) {
      return false;
    }
    return pipelineDispatch.retry(historyId);
  }

  @Transactional
  public boolean deletePipelineHistory(String pipelineId) {
    //工单挂在 history 上，先按 pipeline 取出所有 history 再逐条清理
    List<String> historyIds = pipelineHistoryRepository.listPipelineHistories(pipelineId).stream()
        .map(PipelineHistoryBO::getHistoryId).collect(Collectors.toList());
    historyIds.forEach(historyId -> approvalRequestRepository.deleteByHistoryId(historyId));
    boolean deleteHistory = pipelineHistoryRepository.deleteByPipelineId(pipelineId);
    log.info("delete pipeline history pipelineId={} history={} approvalCount={}", pipelineId, deleteHistory,
        historyIds.size());
    return deleteHistory;
  }

  public boolean deleteDeployment(String deploymentId) {
    if (Objects.isNull(deploymentId) || deploymentId.trim().isEmpty()) {
      return false;
    }
    return deploymentRepository.deleteDeployment(deploymentId);
  }

  public boolean deleteNodeRecords(List<String> nodeIds) {
    if (CollectionUtils.isEmpty(nodeIds)) {
      return true;
    }
    return nodeRecordRepository.deleteRecordByNodeId(nodeIds);
  }

  @Transactional
  public boolean deleteTaskRecord(String recordId) {
    if (isTaskRecordRunning(taskRecordRepository.getTaskRecord(recordId))) {
      throw new ApiException(ErrorCode.TASK_RECORD_IS_RUNNING);
    }
    boolean deleteFeatureHistory = featureHistoryRepository.deleteByRecordId(recordId);
    log.info("delete feature history by task record={} result={}", recordId, deleteFeatureHistory);
    return taskRecordRepository.deleteTaskRecord(recordId);
  }

  /**
   * 批量删除任务执行记录：先按 recordId 级联清理用例执行历史与组件执行日志，再删任务记录，
   * 同一事务内完成，避免留下孤儿历史与日志
   */
  @Transactional
  public boolean deleteTaskRecords(List<String> recordIds) {
    if (CollectionUtils.isEmpty(recordIds)) {
      return true;
    }
    List<String> targetRecordIds = recordIds.stream()
        .filter(Objects::nonNull)
        .map(String::trim)
        .filter(recordId -> !recordId.isEmpty())
        .distinct()
        .collect(Collectors.toList());
    if (CollectionUtils.isEmpty(targetRecordIds)) {
      return true;
    }
    List<TaskRecordBO> taskRecords = taskRecordRepository.getTaskRecordsByIds(targetRecordIds);
    if (CollectionUtils.isNotEmpty(taskRecords)
        && taskRecords.stream().anyMatch(this::isTaskRecordRunning)) {
      throw new ApiException(ErrorCode.TASK_RECORD_IS_RUNNING);
    }
    boolean deleteFeatureHistory = featureHistoryRepository.deleteByRecordIds(targetRecordIds);
    boolean deleteTaskRecord = taskRecordRepository.batchDeleteTaskRecords(targetRecordIds);
    log.info("batch delete task records size={} featureHistory={} taskRecord={}",
        targetRecordIds.size(), deleteFeatureHistory, deleteTaskRecord);
    return deleteFeatureHistory && deleteTaskRecord;
  }

  private boolean isTaskRecordRunning(TaskRecordBO taskRecord) {
    return Objects.nonNull(taskRecord)
        && Objects.equals(ProcessStatus.RUNNING.getType(), taskRecord.getStatus());
  }

  public boolean deleteFeatureHistory(String historyId) {
    return featureHistoryRepository.deleteHistory(historyId);
  }

  @Transactional
  public boolean deleteFeatureHistories(List<String> historyIds) {
    if (CollectionUtils.isEmpty(historyIds)) {
      return true;
    }
    return featureHistoryRepository.batchDeleteHistory(historyIds);
  }

  /**
   * 用例删除时级联清理该用例的执行历史及执行明细，只按 featureId 精确删除，
   * 不会影响同一条 task_record 下其他用例的历史
   */
  @Transactional
  public boolean deleteFeatureHistoriesByFeatureIds(List<String> featureIds) {
    if (CollectionUtils.isEmpty(featureIds)) {
      return true;
    }
    boolean result = featureHistoryRepository.deleteByFeatureIds(featureIds);
    log.info("delete feature histories by features featureIds={} result={}", featureIds, result);
    return result;
  }

  /**
   * 释放环境占用的运行态端口：环境归档或物理删除时由 console 下发
   */
  @Transactional
  public boolean releaseEnvironmentPorts(String envId) {
    if (Objects.isNull(envId) || envId.trim().isEmpty()) {
      return false;
    }
    boolean result = Boolean.TRUE.equals(
        environmentPortRepository.deletePortsByEnvId(envId.trim()));
    log.info("release environment ports envId={} result={}", envId, result);
    return result;
  }

  /**
   * 同步PR节点状态：PR webhook、手动刷新、关闭PR时由console下发。
   * PR审核以Git平台为准，Windy只同步节点记录并推进/终止流水线。
   */
  @Transactional
  public boolean syncPrNode(PrNodeSyncCommand command) {
    if (Objects.isNull(command) || StringUtils.isBlank(command.getHistoryId())
        || Objects.isNull(command.getStatus())) {
      return false;
    }
    String historyId = command.getHistoryId();
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    if (Objects.isNull(history)) {
      log.info("sync pr node history not found historyId={} prId={}", historyId, command.getPrId());
      return false;
    }
    List<NodeRecordBO> records = nodeRecordRepository.getRecordsByHistoryId(historyId);
    if (CollectionUtils.isEmpty(records)) {
      return false;
    }
    Set<String> prNodeIds = resolvePrNodeIds(history.getPipelineId(), command.getExecuteType());
    if (CollectionUtils.isEmpty(prNodeIds)) {
      log.info("sync pr node no matched pr node historyId={} executeType={}", historyId,
          command.getExecuteType());
      return false;
    }
    ProcessStatus status = ProcessStatus.exchange(command.getStatus());
    if (Objects.isNull(status)) {
      return false;
    }
    List<String> messageList = Optional.ofNullable(command.getMessageList())
        .filter(list -> !list.isEmpty()).orElseGet(() -> Collections.singletonList(""));
    if (Boolean.TRUE.equals(command.getTerminateHistory())
        || Objects.equals(ProcessStatus.STOP, status)) {
      return terminateByPrChange(historyId, records, prNodeIds, messageList);
    }
    if (Objects.equals(ProcessStatus.RUNNING, status)) {
      return updateRunningPrRecords(records, prNodeIds, status, messageList);
    }
    return updateCompletePrRecords(historyId, records, prNodeIds, status, messageList);
  }

  private Set<String> resolvePrNodeIds(String pipelineId, String executeType) {
    List<PipelineNodeBO> nodes = pipelineNodeRepository.getPipelineNodes(pipelineId);
    if (CollectionUtils.isEmpty(nodes)) {
      return Collections.emptySet();
    }
    Set<String> targetTypes = StringUtils.isNotBlank(executeType)
        ? Collections.singleton(executeType)
        : new HashSet<>(Arrays.asList(ExecuteType.PR_REVIEW.name(), ExecuteType.PR_MERGE.name()));
    Set<String> nodeIds = new HashSet<>();
    nodes.stream().filter(node -> Objects.nonNull(node.getConfigDetail()))
        .filter(node -> StringUtils.isNotBlank(node.getConfigDetail().getActionId()))
        .forEach(node -> {
          PipelineActionBO action = actionRepository.getAction(node.getConfigDetail().getActionId());
          if (Objects.nonNull(action) && targetTypes.contains(action.getExecuteType())) {
            nodeIds.add(node.getNodeId());
          }
        });
    return nodeIds;
  }

  private boolean terminateByPrChange(String historyId, List<NodeRecordBO> records,
      Set<String> prNodeIds, List<String> messageList) {
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    List<NodeRecordBO> runningPrRecords = records.stream()
        .filter(record -> prNodeIds.contains(record.getNodeId()))
        .filter(record -> Objects.equals(record.getStatus(), ProcessStatus.RUNNING.getType()))
        .collect(Collectors.toList());
    if (Objects.isNull(history) || ProcessStatus.isCompleteStatus(history.getPipelineStatus())) {
      // 已结束的历史不再重复终止，保证webhook重复投递幂等；
      // 但其他节点失败导致流水线已结束时，仍在等待中的PR节点需要单独写入Git关闭/合并备注
      markRunningPrRecordsStopped(historyId, runningPrRecords, messageList);
      return true;
    }
    // 先走统一停止流程，会把历史与所有运行中节点置为STOP，再覆盖PR节点备注
    InternalEvent event = new InternalEvent();
    event.setEventType(EventType.STOP);
    event.setLogType(LogType.PIPELINE);
    event.setTargetId(historyId);
    InternalEventFactory.sendNotifyEvent(event);
    markRunningPrRecordsStopped(historyId, runningPrRecords, messageList);
    return true;
  }

  private void markRunningPrRecordsStopped(String historyId, List<NodeRecordBO> runningPrRecords,
      List<String> messageList) {
    if (CollectionUtils.isEmpty(runningPrRecords)) {
      return;
    }
    List<String> nodeIds = runningPrRecords.stream().map(NodeRecordBO::getNodeId)
        .collect(Collectors.toList());
    for (NodeRecordBO record : runningPrRecords) {
      nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(),
          ProcessStatus.STOP.getType(), messageList);
    }
    updateSubLogStatus(historyId, nodeIds, ProcessStatus.STOP.getType());
    log.info("terminate pipeline by pr change historyId={} updatedPrNodes={}", historyId,
        nodeIds.size());
  }

  private boolean updateRunningPrRecords(List<NodeRecordBO> records, Set<String> prNodeIds,
      ProcessStatus status, List<String> messageList) {
    List<NodeRecordBO> runningRecords = records.stream()
        .filter(record -> prNodeIds.contains(record.getNodeId()))
        .filter(record -> Objects.equals(record.getStatus(), ProcessStatus.RUNNING.getType()))
        .collect(Collectors.toList());
    if (CollectionUtils.isEmpty(runningRecords)) {
      return false;
    }
    for (NodeRecordBO record : runningRecords) {
      nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(), status.getType(),
          messageList);
    }
    return true;
  }

  private boolean updateCompletePrRecords(String historyId, List<NodeRecordBO> records,
      Set<String> prNodeIds, ProcessStatus status, List<String> messageList) {
    List<NodeRecordBO> targetRecords = records.stream()
        .filter(record -> prNodeIds.contains(record.getNodeId()))
        .filter(record -> !ProcessStatus.isCompleteStatus(record.getStatus()))
        .collect(Collectors.toList());
    if (CollectionUtils.isEmpty(targetRecords)) {
      return true;
    }
    for (NodeRecordBO record : targetRecords) {
      nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(), status.getType(),
          messageList);
      updateSubLogStatus(historyId, Collections.singletonList(record.getNodeId()),
          status.getType());
      record.setStatus(status.getType());
      record.setResult(messageList);
    }
    // 通知执行代理推进后续节点与流水线收尾
    targetRecords.forEach(record -> pipelineExecuteProxy.statusChange(record));
    log.info("sync pr node status historyId={} nodeIds={} status={}", historyId,
        targetRecords.stream().map(NodeRecordBO::getNodeId).collect(Collectors.toList()), status);
    return true;
  }

  private void updateSubLogStatus(String historyId, List<String> nodeIds, Integer status) {
    if (CollectionUtils.isEmpty(nodeIds)) {
      return;
    }
    DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLogBySourceRecordId(historyId);
    if (Objects.isNull(dispatchLog)) {
      return;
    }
    nodeIds.forEach(nodeId -> subDispatchLogRepository.updateLogStatus(dispatchLog.getLogId(),
        nodeId, status));
  }
}
