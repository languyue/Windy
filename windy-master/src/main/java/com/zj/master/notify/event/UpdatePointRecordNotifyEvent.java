package com.zj.master.notify.event;

import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.enums.NotifyType;
import com.zj.domain.entity.bo.feature.ExecuteRecordBO;
import com.zj.domain.repository.feature.IExecuteRecordCommandRepository;
import com.zj.master.notify.INotifyEvent;
import com.zj.master.notify.NotifyPayloadMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
@Slf4j
@Component
public class UpdatePointRecordNotifyEvent implements INotifyEvent {

    private final IExecuteRecordCommandRepository executeRecordRepository;

    public UpdatePointRecordNotifyEvent(IExecuteRecordCommandRepository executeRecordRepository) {
        this.executeRecordRepository = executeRecordRepository;
    }

    @Override
    public NotifyType type() {
        return NotifyType.UPDATE_EXECUTE_POINT_RECORD;
    }

    @Override
    public boolean handle(TaskExecutionNotifyEvent resultEvent) {
        log.info("receive execute record update event id = {} event={}", resultEvent.getExecuteId(),
                resultEvent.getParams());
        ExecuteRecordBO executeRecordBO = NotifyPayloadMapper.toExecuteRecordBO(resultEvent);
        //异步执行点结果只更新执行点记录，用例最终状态由 client 汇总主流程与异步分支后通过 UPDATE_FEATURE_HISTORY 统一上报
        return executeRecordRepository.updateStatusAndResult(executeRecordBO);
    }
}
