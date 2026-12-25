package com.zj.master.schedule;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestMetrics;
import com.zj.common.digest.Module;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.repository.feature.IExecuteRecordCommandRepository;
import com.zj.domain.repository.feature.IFeatureHistoryCommandRepository;
import com.zj.domain.repository.feature.ITaskRecordCommandRepository;
import com.zj.domain.repository.pipeline.IApprovalRequestCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.master.infrastructure.lock.IScheduleLock;
import lombok.extern.slf4j.Slf4j;
import org.joda.time.DateTime;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;

@Slf4j
@Component
public class HistoryDataCleanSchedule {

    @Value("${windy.clean.feature}")
    private Integer cleanFeatureTime;

    @Value("${windy.clean.pipeline}")
    private Integer cleanPipelineTime;
    @Value("${windy.clean.task}")
    private Integer cleanTaskTime;

    private final String PIPELINE_HISTORY_DATA_CLEAN = "pipeline_history_data_clean";
    private final String FEATURE_HISTORY_DATA_CLEAN = "feature_history_data_clean";
    private final String TASK_HISTORY_DATA_CLEAN = "task_history_data_clean";

    private final IScheduleLock scheduleLock;
    private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
    private final INodeRecordCommandRepository nodeRecordRepository;
    private final IApprovalRequestCommandRepository approvalRequestRepository;
    private final IFeatureHistoryCommandRepository featureHistoryRepository;
    private final IExecuteRecordCommandRepository executeRecordRepository;
    private final ITaskRecordCommandRepository taskRecordRepository;

    public HistoryDataCleanSchedule(IScheduleLock scheduleLock, IPipelineHistoryCommandRepository pipelineHistoryRepository,
                                    INodeRecordCommandRepository nodeRecordRepository,
                                    IApprovalRequestCommandRepository approvalRequestRepository,
                                    IFeatureHistoryCommandRepository featureHistoryRepository,
                                    IExecuteRecordCommandRepository executeRecordRepository, ITaskRecordCommandRepository taskRecordRepository) {
        this.scheduleLock = scheduleLock;
        this.pipelineHistoryRepository = pipelineHistoryRepository;
        this.nodeRecordRepository = nodeRecordRepository;
        this.approvalRequestRepository = approvalRequestRepository;
        this.featureHistoryRepository = featureHistoryRepository;
        this.executeRecordRepository = executeRecordRepository;
        this.taskRecordRepository = taskRecordRepository;
    }

    @Scheduled(cron = "0 0 23 * * ?")
    public void cleanPipelineHistory() {
        DigestAccess.execute(scheduleSpec("cleanPipelineHistory", "清理流水线历史"), () -> {
            log.info("start scan clean pipeline history");
            boolean tryLock = scheduleLock.tryLock(PIPELINE_HISTORY_DATA_CLEAN);
            markLockAcquired(tryLock);
            if (!tryLock){
                return;
            }
            try {
                log.info("start clean pipeline history");
                long oldTime = new DateTime().minusHours(cleanPipelineTime).getMillis();
                List<PipelineHistoryBO> pipelineHistories = pipelineHistoryRepository.getOldPipelineHistory(oldTime);
                pipelineHistories.forEach(this::deletePipelineHistory);
                DigestMetrics.set("cleaned_count", pipelineHistories.size());
            } finally {
                scheduleLock.unlock(PIPELINE_HISTORY_DATA_CLEAN);
            }
        });
    }

    @Scheduled(cron = "0 0 0 * * ?")
    public void cleanTaskHistory() {
        DigestAccess.execute(scheduleSpec("cleanTaskHistory", "清理任务执行历史"), () -> {
            log.info("start scan clean task history");
            boolean tryLock = scheduleLock.tryLock(TASK_HISTORY_DATA_CLEAN);
            markLockAcquired(tryLock);
            if (!tryLock){
                return;
            }
            try {
                log.info("start clean task record");
                long oldTime = new DateTime().minusHours(cleanTaskTime).getMillis();
                List<TaskRecordBO> pipelineHistories = taskRecordRepository.getOldTaskRecord(oldTime);
                pipelineHistories.forEach(taskRecord -> {
                    try {
                        taskRecordRepository.deleteTaskRecord(taskRecord.getRecordId());
                    }catch (Exception e){
                        log.info("delete task record error", e);
                    }
                });
                DigestMetrics.set("cleaned_count", pipelineHistories.size());
            } finally {
                scheduleLock.unlock(TASK_HISTORY_DATA_CLEAN);
            }
        });
    }

    @Scheduled(cron = "0 0 1 * * ?")
    public void cleanFeatureHistory() {
        DigestAccess.execute(scheduleSpec("cleanFeatureHistory", "清理用例执行历史"), () -> {
            log.info("start scan clean feature history");
            boolean tryLock = scheduleLock.tryLock(FEATURE_HISTORY_DATA_CLEAN);
            markLockAcquired(tryLock);
            if (!tryLock){
                return;
            }

            try {
                log.info("start clean feature history");
                long featureOldTime = new DateTime().minusHours(cleanFeatureTime).getMillis();
                List<FeatureHistoryBO> featureHistories = featureHistoryRepository.getOldFeatureHistory(featureOldTime);
                featureHistories.forEach(this::deleteFeatureHistories);
                DigestMetrics.set("cleaned_count", featureHistories.size());
            } finally {
                scheduleLock.unlock(FEATURE_HISTORY_DATA_CLEAN);
            }
        });
    }

    private AccessSpec scheduleSpec(String taskName, String taskDesc) {
        return AccessSpec.of(Module.SYSTEM, "system.schedule.trigger")
                .actor(DigestContext.SYSTEM_ACTOR, DigestContext.SYSTEM_ACTOR)
                .subject("schedule_task", taskName, taskDesc);
    }

    private void markLockAcquired(boolean tryLock) {
        DigestContext context = DigestContextHolder.current();
        if (context != null) {
            context.attr("lock_acquired", tryLock);
        }
    }

    private void deletePipelineHistory(PipelineHistoryBO pipelineHistory) {
        try {
            String historyId = pipelineHistory.getHistoryId();
            //审批工单挂在 history 上，与节点记录、历史一起清理，避免残留孤儿工单
            boolean deleteApproval = approvalRequestRepository.deleteByHistoryId(historyId);
            boolean deleteRecord = nodeRecordRepository.deleteRecordByHistoryId(historyId);
            boolean deleteHistory = pipelineHistoryRepository.deleteByHistoryId(historyId);
            log.info("delete pipeline history result deleteHistory={} deleteRecord={} deleteApproval={}",
                    deleteHistory, deleteRecord, deleteApproval);
        } catch (Exception e) {
            log.info("delete pipeline history error", e);
        }
    }

    private void deleteFeatureHistories(FeatureHistoryBO featureHistoryBO) {
        boolean deleteRecord = executeRecordRepository.deleteByHistoryId(featureHistoryBO.getHistoryId());
        boolean deleteHistory = featureHistoryRepository.deleteHistory(featureHistoryBO.getHistoryId());
        log.info("delete feature history result deleteHistory={} deleteRecord={}", deleteHistory, deleteRecord);
    }
}
