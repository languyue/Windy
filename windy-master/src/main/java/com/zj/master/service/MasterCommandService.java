package com.zj.master.service;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.rpc.command.ApproveCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.model.rpc.command.TaskRecordCommand;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.pipeline.ApprovalRequestBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.feature.IFeatureHistoryCommandRepository;
import com.zj.domain.repository.feature.ITaskRecordCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.master.dispatch.pipeline.PipelineDispatch;
import com.zj.master.dispatch.pipeline.PipelineStageSnapshotBuilder;
import com.zj.domain.repository.pipeline.IApprovalRequestCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.service.IEnvironmentPortCommandRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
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

  public MasterCommandService(INodeRecordCommandRepository nodeRecordRepository,
      IApprovalRequestCommandRepository approvalRequestRepository,
      IPipelineHistoryCommandRepository pipelineHistoryRepository,
      ITaskRecordCommandRepository taskRecordRepository,
      IFeatureHistoryCommandRepository featureHistoryRepository,
      IUserQueryRepository userRepository,
      UniqueIdService uniqueIdService,
      PipelineDispatch pipelineDispatch,
      IEnvironmentPortCommandRepository environmentPortRepository,
      PipelineStageSnapshotBuilder stageSnapshotBuilder) {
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
    boolean deleteHistory = pipelineHistoryRepository.deleteByPipelineId(pipelineId);
    //工单挂在 history 上，先按 pipeline 取出所有 history 再逐条清理
    List<String> historyIds = pipelineHistoryRepository.listPipelineHistories(pipelineId).stream()
        .map(PipelineHistoryBO::getHistoryId).collect(Collectors.toList());
    historyIds.forEach(historyId -> approvalRequestRepository.deleteByHistoryId(historyId));
    log.info("delete pipeline history pipelineId={} history={} approvalCount={}", pipelineId, deleteHistory,
        historyIds.size());
    return deleteHistory;
  }

  public boolean deleteNodeRecords(List<String> nodeIds) {
    if (CollectionUtils.isEmpty(nodeIds)) {
      return true;
    }
    return nodeRecordRepository.deleteRecordByNodeId(nodeIds);
  }

  @Transactional
  public boolean deleteTaskRecord(String recordId) {
    boolean deleteFeatureHistory = featureHistoryRepository.deleteByRecordId(recordId);
    log.info("delete feature history by task record={} result={}", recordId, deleteFeatureHistory);
    return taskRecordRepository.deleteTaskRecord(recordId);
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
}
