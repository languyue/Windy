package com.zj.master.notify.event;

import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.master.dispatch.pipeline.recovery.InFlightNodeRegistry;
import com.zj.master.notify.INotifyEvent;
import com.zj.master.notify.NotifyPayloadMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
@Slf4j
@Service
public class CreateNodeRecordEvent implements INotifyEvent {

  private final INodeRecordCommandRepository nodeRecordRepository;
  private final ISubDispatchLogCommandRepository subDispatchLogRepository;
  private final InFlightNodeRegistry inFlightNodeRegistry;

  public CreateNodeRecordEvent(INodeRecordCommandRepository nodeRecordRepository,
      ISubDispatchLogCommandRepository subDispatchLogRepository,
      InFlightNodeRegistry inFlightNodeRegistry) {
    this.nodeRecordRepository = nodeRecordRepository;
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.inFlightNodeRegistry = inFlightNodeRegistry;
  }

  @Override
  public NotifyType type() {
    return NotifyType.CREATE_NODE_RECORD;
  }

  @Override
  public boolean handle(TaskExecutionNotifyEvent resultEvent) {
    log.info("receive node record create event id = {} event={}", resultEvent.getExecuteId(),
        resultEvent.getParams());
    NodeRecordBO nodeRecord = NotifyPayloadMapper.toNodeRecordBO(resultEvent);
    if (Objects.isNull(nodeRecord)) {
      return false;
    }
    String historyId = nodeRecord.getHistoryId();
    String nodeId = nodeRecord.getNodeId();
    String recordId = nodeRecord.getRecordId();
    if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId) || StringUtils.isBlank(recordId)) {
      log.warn("create node record payload missing key field recordId={}", resultEvent.getExecuteId());
      return false;
    }
    NodeRecordBO existing = nodeRecordRepository.getRecordsByNodeIdAndHistory(historyId, nodeId);
    if (Objects.isNull(existing)) {
      if (!saveNodeRecord(nodeRecord)) {
        //唯一键冲突等保存失败：重读判定是否已被另一路通知先建行
        existing = nodeRecordRepository.getRecordsByNodeIdAndHistory(historyId, nodeId);
        if (Objects.isNull(existing)) {
          return false;
        }
      } else {
        updateClientIp(resultEvent, nodeId);
        inFlightNodeRegistry.bindRecordId(historyId, nodeId, recordId);
        return true;
      }
    }

    if (Objects.equals(existing.getRecordId(), recordId)) {
      //同一 epoch 的重复 CREATE（通知重试/queryOnly 恢复重发）按幂等处理，刷新实际落点
      updateClientIp(resultEvent, nodeId);
      inFlightNodeRegistry.bindRecordId(historyId, nodeId, recordId);
      return true;
    }
    if (ProcessStatus.isCompleteStatus(existing.getStatus())) {
      log.info("node record already complete, drop stale create notify historyId={} nodeId={} existingRecordId={} recordId={}",
          historyId, nodeId, existing.getRecordId(), recordId);
      return true;
    }
    if (inFlightNodeRegistry.isStaleEpoch(historyId, nodeId, recordId)) {
      log.info("drop stale epoch create notify historyId={} nodeId={} existingRecordId={} recordId={}",
          historyId, nodeId, existing.getRecordId(), recordId);
      return true;
    }
    //恢复/重建场景下复用 (history_id, node_id) 唯一行并切换到新 recordId，避免新记录插入冲突
    Integer status = Objects.nonNull(nodeRecord.getStatus()) ? nodeRecord.getStatus()
        : ProcessStatus.RUNNING.getType();
    boolean reset = nodeRecordRepository.resetNodeRecord(historyId, nodeId, recordId, status);
    if (!reset) {
      log.warn("reset node record for new epoch failed historyId={} nodeId={} recordId={}",
          historyId, nodeId, recordId);
      return false;
    }
    log.info("switch node record epoch historyId={} nodeId={} oldRecordId={} newRecordId={}",
        historyId, nodeId, existing.getRecordId(), recordId);
    updateClientIp(resultEvent, nodeId);
    inFlightNodeRegistry.bindRecordId(historyId, nodeId, recordId);
    return true;
  }

  private boolean saveNodeRecord(NodeRecordBO nodeRecord) {
    try {
      return nodeRecordRepository.saveNodeRecord(nodeRecord);
    } catch (RuntimeException e) {
      log.warn("save node record error historyId={} nodeId={} recordId={} message={}",
          nodeRecord.getHistoryId(), nodeRecord.getNodeId(), nodeRecord.getRecordId(),
          e.getMessage());
      return false;
    }
  }

  private void updateClientIp(TaskExecutionNotifyEvent resultEvent, String nodeId) {
    subDispatchLogRepository.updateSubLogClientIp(resultEvent.getLogId(), nodeId,
        resultEvent.getClientIp());
  }
}
