package com.zj.master.notify.event;

import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.model.generate.GenerateDetail;
import com.zj.domain.entity.bo.service.GenerateRecordBO;
import com.zj.contract.support.enums.NotifyType;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.service.IGenerateRecordCommandRepository;
import com.zj.master.notify.INotifyEvent;
import com.zj.master.notify.NotifyPayloadMapper;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;

@Slf4j
@Component
public class CreateGenerateRecordEvent implements INotifyEvent {

  private final IGenerateRecordCommandRepository generateRecordRepository;
  private final IDispatchLogCommandRepository dispatchLogRepository;

  public CreateGenerateRecordEvent(IGenerateRecordCommandRepository generateRecordRepository,
      IDispatchLogCommandRepository dispatchLogRepository) {
    this.generateRecordRepository = generateRecordRepository;
    this.dispatchLogRepository = dispatchLogRepository;
  }

  @Override
  public NotifyType type() {
    return NotifyType.CREATE_GENERATE_MAVEN;
  }

  @Override
  public boolean handle(TaskExecutionNotifyEvent resultEvent) {
    log.info("receive generate create record ={}", resultEvent.getParams());
    GenerateRecordBO recordDto = NotifyPayloadMapper.toGenerateRecordBO(resultEvent);
    if (Objects.isNull(recordDto)) {
      return false;
    }
    // 版本以载荷顶层字段为准，兼容旧客户端只在 generateParams 中携带版本的情况
    GenerateDetail generateDetail = recordDto.getGenerateParams();
    if (StringUtils.isBlank(recordDto.getVersion()) && Objects.nonNull(generateDetail)) {
      recordDto.setVersion(generateDetail.getVersion());
    }
    if (StringUtils.isBlank(recordDto.getServiceId()) || StringUtils.isBlank(recordDto.getVersion())) {
      log.warn("generate create record missing serviceId or version, recordId={}", recordDto.getRecordId());
      return false;
    }
    boolean result = createOrReplace(recordDto);
    if (result) {
      //建立调度日志与生成记录的关联，便于按记录查询调度日志
      updateSourceRecord(resultEvent.getLogId(), recordDto.getRecordId());
    }
    return result;
  }

  private boolean createOrReplace(GenerateRecordBO recordDto) {
    List<GenerateRecordBO> generateRecords = generateRecordRepository.getGenerateRecord(recordDto.getServiceId(),
        recordDto.getVersion());
    if (CollectionUtils.isEmpty(generateRecords)) {
      return generateRecordRepository.create(recordDto);
    }
    // 通知重复发送时同一条记录直接幂等返回，避免重复插入撞唯一索引
    boolean sameRecord = generateRecords.stream()
        .anyMatch(record -> Objects.equals(record.getRecordId(), recordDto.getRecordId()));
    if (sameRecord) {
      return true;
    }
    // 失败版本允许重新发起并生成新的 recordId：旧记录不删会使唯一索引冲突，
    // 且后续 UPDATE 按新 recordId 永远匹配不到记录
    generateRecords.forEach(record -> generateRecordRepository.delete(record.getRecordId()));
    return generateRecordRepository.create(recordDto);
  }

  private void updateSourceRecord(String logId, String recordId) {
    if (StringUtils.isBlank(logId) || StringUtils.isBlank(recordId)) {
      return;
    }
    try {
      dispatchLogRepository.updateLogSourceRecord(logId, recordId);
    } catch (Exception e) {
      log.warn("update generate dispatch log source record error logId={} recordId={}", logId,
          recordId, e);
    }
  }
}
