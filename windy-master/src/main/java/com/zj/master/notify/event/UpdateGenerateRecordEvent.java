package com.zj.master.notify.event;

import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.domain.entity.bo.service.GenerateRecordBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.service.IGenerateRecordCommandRepository;
import java.util.Objects;

import com.zj.master.notify.INotifyEvent;
import com.zj.master.notify.NotifyPayloadMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class UpdateGenerateRecordEvent implements INotifyEvent {

  private final IGenerateRecordCommandRepository generateRecordRepository;
  private final IDispatchLogCommandRepository dispatchLogRepository;

  public UpdateGenerateRecordEvent(IGenerateRecordCommandRepository generateRecordRepository,
      IDispatchLogCommandRepository dispatchLogRepository) {
    this.generateRecordRepository = generateRecordRepository;
    this.dispatchLogRepository = dispatchLogRepository;
  }

  @Override
  public NotifyType type() {
    return NotifyType.UPDATE_GENERATE_MAVEN;
  }

  @Override
  public boolean handle(TaskExecutionNotifyEvent resultEvent) {
    log.info("receive generate record update event={}", resultEvent.getParams());
    GenerateRecordBO recordDto = NotifyPayloadMapper.toGenerateRecordBO(resultEvent);
    if (Objects.isNull(recordDto)) {
      return false;
    }

    GenerateRecordBO update = new GenerateRecordBO();
    update.setRecordId(resultEvent.getExecuteId());
    update.setGenerateResult(recordDto.getGenerateResult());
    update.setStatus(resultEvent.getStatus().getType());
    boolean updateResult = generateRecordRepository.update(update);
    if (updateResult && ProcessStatus.isCompleteStatus(update.getStatus())) {
      //生成记录落库成功后再收尾调度日志；日志回写失败不影响记录更新结果，避免 client 无限重试
      updateDispatchLog(resultEvent.getLogId(), update.getStatus());
    }
    return updateResult;
  }

  private void updateDispatchLog(String logId, Integer status) {
    if (StringUtils.isBlank(logId)) {
      return;
    }
    try {
      boolean updateLog = dispatchLogRepository.updateLogStatus(logId, status);
      log.info("update generate dispatch log status logId={} status={} result={}", logId, status,
          updateLog);
    } catch (Exception e) {
      log.warn("update generate dispatch log status error logId={} status={}", logId, status, e);
    }
  }
}
