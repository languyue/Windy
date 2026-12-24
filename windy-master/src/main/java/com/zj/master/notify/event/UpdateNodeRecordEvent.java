package com.zj.master.notify.event;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.support.NodeContextKeys;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.master.dispatch.pipeline.PipelineExecuteProxy;
import com.zj.master.dispatch.pipeline.recorder.PipelineArtifactRecorder;
import com.zj.master.dispatch.pipeline.recorder.EnvironmentDeployRecorder;
import com.zj.master.dispatch.pipeline.recorder.PipelineDeploymentRecorder;
import com.zj.master.dispatch.pipeline.recovery.InFlightNode;
import com.zj.master.dispatch.pipeline.recovery.InFlightNodeRegistry;
import com.zj.master.notify.INotifyEvent;
import com.zj.master.notify.NotifyPayloadMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
@Slf4j
@Service
public class UpdateNodeRecordEvent implements INotifyEvent {

  /**
   * 运行中进度通知的落库间隔。构建日志每秒推送一次且带着完整日志，
   * 不节流会把数据库写放大几十倍
   */
  private static final long PROGRESS_PERSIST_INTERVAL_MILLIS = 2000L;
  private static final int PROGRESS_MAP_CLEAN_THRESHOLD = 1000;
  private static final long PROGRESS_MAP_RETAIN_MILLIS = TimeUnit.MINUTES.toMillis(2);

  private final INodeRecordCommandRepository nodeRecordRepository;
  private final PipelineExecuteProxy pipelineExecuteProxy;
  private final ISubDispatchLogCommandRepository subTaskLogRepository;
  private final PipelineArtifactRecorder artifactRecorder;
  private final PipelineDeploymentRecorder deploymentRecorder;
  private final EnvironmentDeployRecorder environmentDeployRecorder;
  private final InFlightNodeRegistry inFlightNodeRegistry;

  public UpdateNodeRecordEvent(INodeRecordCommandRepository nodeRecordRepository,
      PipelineExecuteProxy pipelineExecuteProxy,
      ISubDispatchLogCommandRepository subTaskLogRepository,
      PipelineArtifactRecorder artifactRecorder, PipelineDeploymentRecorder deploymentRecorder,
      EnvironmentDeployRecorder environmentDeployRecorder,
      InFlightNodeRegistry inFlightNodeRegistry) {
    this.nodeRecordRepository = nodeRecordRepository;
    this.pipelineExecuteProxy = pipelineExecuteProxy;
    this.subTaskLogRepository = subTaskLogRepository;
    this.artifactRecorder = artifactRecorder;
    this.deploymentRecorder = deploymentRecorder;
    this.environmentDeployRecorder = environmentDeployRecorder;
    this.inFlightNodeRegistry = inFlightNodeRegistry;
  }

  private final Map<String, Long> progressUpdateTimes = new ConcurrentHashMap<>();

  @Override
  public NotifyType type() {
    return NotifyType.UPDATE_NODE_RECORD;
  }

  @Override
  public boolean handle(TaskExecutionNotifyEvent resultEvent) {
    log.info("receive node record update event id = {} event={} status={}", resultEvent.getExecuteId(),
        resultEvent.getExecuteType(), resultEvent.getStatus());
    String recordId = resultEvent.getExecuteId();
    NodeRecordBO oldNodeRecord = nodeRecordRepository.getRecordById(recordId);
    if (Objects.isNull(oldNodeRecord)) {
      //失联恢复切换 epoch 后旧记录迟到的通知：按 (historyId,nodeId) 当前记录判断并丢弃
      if (isStaleEpochByPayload(resultEvent, recordId)) {
        progressUpdateTimes.remove(recordId);
        return true;
      }
      //CREATE 通知未到或失败时记录还不存在，直接更新会 NPE；
      //返回失败让 client 侧保留事件并按重试处理
      log.warn("node record is not exist, recordId={}", recordId);
      progressUpdateTimes.remove(recordId);
      return false;
    }

    if (inFlightNodeRegistry.isStaleEpoch(oldNodeRecord.getHistoryId(), oldNodeRecord.getNodeId(),
        recordId)) {
      log.info("drop stale epoch update notify historyId={} nodeId={} recordId={}",
          oldNodeRecord.getHistoryId(), oldNodeRecord.getNodeId(), recordId);
      progressUpdateTimes.remove(recordId);
      return true;
    }

    if (ProcessStatus.isCompleteStatus(oldNodeRecord.getStatus())) {
      if (!isExternalDrivenNode(resultEvent.getExecuteType())) {
        //如果任务已经是完结状态，不能再更新记录
        //审批节点完成需要由负责人在console界面操作而不是在通知中完成，所以审批完成可以继续执行下一个节点
        log.info("node record status completed, not update recordId={}", oldNodeRecord.getRecordId());
        progressUpdateTimes.remove(recordId);
        return true;
      }
      if (!Objects.equals(oldNodeRecord.getStatus(), resultEvent.getStatus().getType())) {
        //外部驱动节点已有终态时，迟到的旧通知（如 RUNNING 进度）不得覆盖终态
        log.info("external driven node completed, drop stale notify recordId={} oldStatus={} notifyStatus={}",
            recordId, oldNodeRecord.getStatus(), resultEvent.getStatus());
        progressUpdateTimes.remove(recordId);
        return true;
      }
    }

    NodeRecordBO nodeRecord = NotifyPayloadMapper.toNodeRecordBO(resultEvent);
    nodeRecord.setRecordId(recordId);
    nodeRecord.setStatus(resultEvent.getStatus().getType());
    applyContext(resultEvent, oldNodeRecord, nodeRecord);

    if (isProgressUpdate(resultEvent, oldNodeRecord) && !hasResumeContext(resultEvent)) {
      return handleProgressUpdate(resultEvent, nodeRecord);
    }
    progressUpdateTimes.remove(recordId);
    evictProgressTimesIfNeeded();

    if (!ProcessStatus.isCompleteStatus(nodeRecord.getStatus())) {
      inFlightNodeRegistry.bindRecordId(oldNodeRecord.getHistoryId(), oldNodeRecord.getNodeId(),
          recordId);
    }
    boolean updateStatus = nodeRecordRepository.updateNodeRecord(nodeRecord);
    subTaskLogRepository.updateLogStatus(resultEvent.getLogId(), nodeRecord.getNodeId(),
        nodeRecord.getStatus());
    if (ProcessStatus.isCompleteStatus(nodeRecord.getStatus())) {
      //制品归档与部署记录必须在状态流转前落库，保证后续节点与收尾逻辑能读到最新记录
      artifactRecorder.record(nodeRecord);
      deploymentRecorder.record(nodeRecord);
      environmentDeployRecorder.record(nodeRecord);
      InFlightNode removed = inFlightNodeRegistry.complete(nodeRecord.getHistoryId(),
          nodeRecord.getNodeId());
      if (Objects.nonNull(removed) && removed.getState() != InFlightNode.LostState.NONE) {
        log.info("client lost recovery finished by terminal notify historyId={} nodeId={} state={} recordId={} status={}",
            nodeRecord.getHistoryId(), nodeRecord.getNodeId(), removed.getState(), recordId,
            nodeRecord.getStatus());
      }
    }

    //单个节点状态变化要通知给执行者，然后执行一下节点的任务
    pipelineExecuteProxy.statusChange(nodeRecord);
    return updateStatus;
  }

  /**
   * 按载荷中的 (historyId,nodeId) 找到当前记录，recordId 不一致说明是旧 epoch 的迟到通知
   */
  private boolean isStaleEpochByPayload(TaskExecutionNotifyEvent resultEvent, String recordId) {
    NodeRecordBO payload = NotifyPayloadMapper.toNodeRecordBO(resultEvent);
    if (Objects.isNull(payload) || StringUtils.isBlank(payload.getHistoryId())
        || StringUtils.isBlank(payload.getNodeId())) {
      return false;
    }
    NodeRecordBO existing = nodeRecordRepository.getRecordsByNodeIdAndHistory(payload.getHistoryId(),
        payload.getNodeId());
    if (Objects.isNull(existing) || Objects.equals(existing.getRecordId(), recordId)) {
      return false;
    }
    log.info("drop stale epoch update notify historyId={} nodeId={} notifyRecordId={} currentRecordId={}",
        payload.getHistoryId(), payload.getNodeId(), recordId, existing.getRecordId());
    return true;
  }

  /**
   * 节点上下文写入：保留已落库的续查上下文，避免后续进度通知把它覆盖掉
   */
  private void applyContext(TaskExecutionNotifyEvent resultEvent, NodeRecordBO oldNodeRecord,
      NodeRecordBO nodeRecord) {
    Map<String, Object> incoming = resultEvent.getContext();
    if (Objects.isNull(incoming)) {
      return;
    }
    Map<String, Object> context = new LinkedHashMap<>(incoming);
    Map<String, Object> oldContext = oldNodeRecord.getPipelineContext();
    if (!context.containsKey(NodeContextKeys.RESUME_CONTEXT) && Objects.nonNull(oldContext)
        && oldContext.containsKey(NodeContextKeys.RESUME_CONTEXT)) {
      context.put(NodeContextKeys.RESUME_CONTEXT, oldContext.get(NodeContextKeys.RESUME_CONTEXT));
    }
    nodeRecord.setPipelineContext(context);
  }

  private boolean hasResumeContext(TaskExecutionNotifyEvent resultEvent) {
    Map<String, Object> context = resultEvent.getContext();
    return Objects.nonNull(context) && context.containsKey(NodeContextKeys.RESUME_CONTEXT);
  }

  /**
   * 由外部事件驱动完成的节点：master 已在同步结果时写入终态，客户端回传仍需继续推进流程
   */
  private boolean isExternalDrivenNode(String executeType) {
    return ExecuteType.APPROVAL.name().equals(executeType)
        || ExecuteType.PR_REVIEW.name().equals(executeType)
        || ExecuteType.PR_MERGE.name().equals(executeType);
  }

  /**
   * 运行中的进度通知只刷新日志展示，旧记录也还在 RUNNING 才需要节流
   */
  private boolean isProgressUpdate(TaskExecutionNotifyEvent resultEvent, NodeRecordBO oldNodeRecord) {
    return Objects.equals(ProcessStatus.RUNNING, resultEvent.getStatus())
        && Objects.equals(ProcessStatus.RUNNING.getType(), oldNodeRecord.getStatus());
  }

  private boolean handleProgressUpdate(TaskExecutionNotifyEvent resultEvent, NodeRecordBO nodeRecord) {
    String recordId = resultEvent.getExecuteId();
    long now = System.currentTimeMillis();
    Long lastTime = progressUpdateTimes.get(recordId);
    if (Objects.nonNull(lastTime) && now - lastTime < PROGRESS_PERSIST_INTERVAL_MILLIS) {
      //跳过节流的通知不再落库，也不触发状态流转与日志状态更新
      return true;
    }
    progressUpdateTimes.put(recordId, now);
    return nodeRecordRepository.updateNodeRecord(nodeRecord);
  }

  /**
   * 终态未上报的异常记录不会走到清理点，按数量阈值兜底清理过期时间戳
   */
  private void evictProgressTimesIfNeeded() {
    if (progressUpdateTimes.size() < PROGRESS_MAP_CLEAN_THRESHOLD) {
      return;
    }
    long expireBefore = System.currentTimeMillis() - PROGRESS_MAP_RETAIN_MILLIS;
    progressUpdateTimes.entrySet().removeIf(entry -> entry.getValue() < expireBefore);
  }
}
