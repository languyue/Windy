package com.zj.master.dispatch.pipeline;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestMetrics;
import com.zj.common.digest.Module;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.master.dispatch.pipeline.listener.IPipelineEndListener;
import com.zj.master.entity.vo.NodeStatusChange;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 监听node节点变化，更新流水线状态
 *
 * @author guyuelan
 * @since 2023/3/30
 */
@Slf4j
@Component
public class PipelineEndProcessor {

  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final INodeRecordQueryRepository nodeRecordRepository;
  private final IDispatchLogCommandRepository dispatchLogRepository;
  private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
  private final List<IPipelineEndListener> pipelineEndListeners;

  public PipelineEndProcessor(IPipelineNodeQueryRepository pipelineNodeRepository,
      INodeRecordQueryRepository nodeRecordRepository, IDispatchLogCommandRepository dispatchLogRepository,
      IPipelineHistoryCommandRepository pipelineHistoryRepository,
      List<IPipelineEndListener> pipelineEndListeners) {
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.nodeRecordRepository = nodeRecordRepository;
    this.dispatchLogRepository = dispatchLogRepository;
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.pipelineEndListeners = pipelineEndListeners;
  }

  public void statusChange(NodeStatusChange change) {
    if (change == null) {
      return;
    }
    String historyId = change.getHistoryId();
    AccessSpec spec = AccessSpec.of(Module.PIPELINE, "pipeline.execute.finish")
        .actor(DigestContext.SYSTEM_ACTOR, DigestContext.SYSTEM_ACTOR)
        .bizKey(historyId == null ? "" : "historyId:" + historyId)
        .subject("pipeline_history", historyId == null ? "" : historyId, null);
    DigestAccess.execute(spec, () -> {
      if (change.getProcessStatus() != null && change.getProcessStatus().isFailStatus()) {
        DigestContext context = DigestContextHolder.current();
        if (context != null) {
          context.fail(ErrorCode.ERROR.getCode(), "pipeline status=" + change.getProcessStatus());
        }
      }
      doStatusChange(change);
    });
  }

  private void doStatusChange(NodeStatusChange change) {
    if (change == null || change.getHistoryId() == null || change.getProcessStatus() == null) {
      return;
    }
    String historyId = change.getHistoryId();
    log.info("receive pipeline notify historyId={}", historyId);
    // 已结束的流水线不再被重复回调或后到的节点状态改写
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    if (Objects.nonNull(history) && ProcessStatus.isCompleteStatus(history.getPipelineStatus())) {
      log.info("pipeline history already complete historyId={} status={}", historyId,
          history.getPipelineStatus());
      return;
    }
    //1 如果是失败状态，那么直接更新流水线执行状态
    if (change.getProcessStatus().isFailStatus()) {
      pipelineHistoryRepository.updateStatus(change.getHistoryId(), change.getProcessStatus());
      dispatchLogRepository.updateLogStatus(change.getLogId(), change.getProcessStatus().getType());
      notifyPipelineEnd(change);
      return;
    }

    //2 节点运行成功状态，找到流水线历史下所有节点的执行记录
    List<NodeRecordBO> recordList = nodeRecordRepository.getRecordsByHistoryId(change.getHistoryId());
    if (Objects.isNull(recordList)) {
      recordList = Collections.emptyList();
    }
    DigestMetrics.set("node_record_count", recordList.size());
    // 只有成功或忽略失败的节点才是可推进的终态，失败节点同样是终态，不能让并行节点的成功回调误判整线成功
    Set<String> successNodeIds = recordList.stream()
        .filter(nodeRecord -> isSuccessStatus(nodeRecord.getStatus()))
        .map(NodeRecordBO::getNodeId).collect(Collectors.toSet());

    //3 如果所有节点执行都是成功则流水线执行完成
    PipelineNodeBO pipelineNode = pipelineNodeRepository.getPipelineNode(change.getNodeId());
    if (Objects.isNull(pipelineNode)) {
      log.warn("pipeline node not found nodeId={}", change.getNodeId());
      return;
    }
    List<PipelineNodeBO> pipelineNodes = pipelineNodeRepository.getPipelineNodes(
        pipelineNode.getPipelineId());
    if (Objects.isNull(pipelineNodes)) {
      log.warn("pipeline nodes not found pipelineId={}", pipelineNode.getPipelineId());
      return;
    }
    boolean isAllComplete = pipelineNodes.stream().map(PipelineNodeBO::getNodeId)
        .allMatch(successNodeIds::contains);
    if (isAllComplete) {
      log.info("pipeline run complete success historyId={}", change.getHistoryId());
      pipelineHistoryRepository.updateStatus(change.getHistoryId(), ProcessStatus.SUCCESS);
      //这里必须用logId，historyId与logId是两个独立的id，用错会让任务日志永远停在RUNNING
      dispatchLogRepository.updateLogStatus(change.getLogId(), ProcessStatus.SUCCESS.getType());
      notifyPipelineEnd(change);
    }
  }

  private boolean isSuccessStatus(Integer status) {
    return Objects.equals(status, ProcessStatus.SUCCESS.getType())
        || Objects.equals(status, ProcessStatus.IGNORE_FAIL.getType());
  }

  void notifyPipelineEnd(NodeStatusChange statusChange) {
    pipelineEndListeners.forEach(listener -> listener.handleEnd(statusChange));
  }

}
