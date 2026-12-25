package com.zj.master.schedule;

import com.zj.contract.interaction.discover.IInstanceDiscover;
import com.zj.remote.discover.DiscoverService;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.pipeline.PipelineConfig;
import com.zj.contract.support.enums.LogType;
import com.zj.common.utils.TraceUtils;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.master.entity.vo.ScheduleHolder;
import com.zj.master.infrastructure.lock.IScheduleLock;
import com.zj.master.service.TaskLogService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.boot.CommandLineRunner;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.Trigger;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/7/19
 */
@Slf4j
@Component
public class PipelineSchedule implements CommandLineRunner {

    public static final String PIPELINE_SCHEDULE = "pipeline_schedule";
    private final IScheduleLock lockRepository;
    private final IPipelineQueryRepository pipelineRepository;
    private final TaskScheduler taskScheduler;
    private final TaskLogService taskLogService;
    private final IInstanceDiscover instanceDiscover;

    private final Map<String, ScheduleHolder> scheduledMap = new ConcurrentHashMap<>();

    public PipelineSchedule(IScheduleLock lockRepository,
                            IPipelineQueryRepository pipelineRepository, TaskScheduler taskScheduler,
                            TaskLogService taskLogService, IInstanceDiscover instanceDiscover) {
        this.lockRepository = lockRepository;
        this.pipelineRepository = pipelineRepository;
        this.taskScheduler = taskScheduler;
        this.taskLogService = taskLogService;
        this.instanceDiscover = instanceDiscover;
    }

    /**
     * 5分钟检查一次是否有新的定时任务需要执行或者修改
     * */
    @Scheduled(cron = "0 0/5 * * * ?")
    public void scanTaskLog() {
        // 这里只做 DB 读取和 cron 注册，不需要 client 在线；对端存活在触发派发时再判断
        log.debug("start scan schedule pipeline");
        loadSchedulePipeline();
    }


    @Override
    public void run(String... args) throws Exception {
        loadSchedulePipeline();
    }

    private void loadSchedulePipeline() {
        try {
            TraceUtils.initTrace();
            List<PipelineBO> pipelines = pipelineRepository.getSchedulePipelines().stream()
                    .filter(pipeline -> Objects.nonNull(pipeline.getPipelineConfig()))
                    .filter(this::notExistLocalMap)
                    .collect(Collectors.toList());
            if (CollectionUtils.isEmpty(pipelines)) {
                return;
            }

            log.info("start run task");
            pipelines.forEach(pipeline -> {
                PipelineConfig pipelineConfig = pipeline.getPipelineConfig();
                Trigger trigger = new CronTrigger(pipelineConfig.getSchedule());
                ScheduledFuture<?> scheduledFuture = taskScheduler.schedule(() -> {
                    if (!lockRepository.tryLock(PIPELINE_SCHEDULE)) {
                        log.info("pipeline do not have lock pipelineId={}", pipeline.getPipelineId());
                        return;
                    }
                    try {
                        // 注册 cron 时 client 可能还没启动，但真到触发时刻必须有节点在线，
                        // 否则会在没有执行者的情况下建出历史记录，流水线永久停在 RUNNING
                        if (!instanceDiscover.hasInstance(DiscoverService.WINDY_Client)) {
                            log.warn("no client online, skip scheduled pipeline pipelineId={}",
                                    pipeline.getPipelineId());
                            return;
                        }
                        log.info("start dispatch pipeline task pipelineId={}", pipeline.getPipelineId());
                        DispatchTaskModel dispatchPipeline = new DispatchTaskModel();
                        dispatchPipeline.setType(LogType.PIPELINE.getType());
                        dispatchPipeline.setSourceName(pipeline.getPipelineName());
                        dispatchPipeline.setSourceIds(Collections.singletonList(pipeline.getPipelineId()));
                        taskLogService.createTask(dispatchPipeline);
                    } finally {
                        lockRepository.unlock(PIPELINE_SCHEDULE);
                    }
                }, trigger);

                ScheduleHolder scheduleHolder = new ScheduleHolder();
                scheduleHolder.setScheduledFuture(scheduledFuture);
                scheduleHolder.setCron(pipelineConfig.getSchedule());
                scheduledMap.put(pipeline.getPipelineId(), scheduleHolder);
            });
        } catch (Exception e) {
            log.info("handle schedule pipeline  error", e);
        } finally {
            TraceUtils.removeTrace();
        }
    }

    private boolean notExistLocalMap(PipelineBO pipeline) {
        ScheduleHolder holder = scheduledMap.get(pipeline.getPipelineId());
        if (Objects.isNull(holder)) {
            return true;
        }

        PipelineConfig pipelineConfig = pipeline.getPipelineConfig();
        if (!Objects.equals(holder.getCron(), pipelineConfig.getSchedule())) {
            //如果定时任务发生改变需要将之前的定时任务取消，后面会重新添加新的定时任务
            holder.getScheduledFuture().cancel(true);
            scheduledMap.remove(pipeline.getPipelineId());
            log.info("remove pipeline old schedule = {} pipelineId={} new schedule={}", holder.getCron(),
                    pipeline.getPipelineId(), pipelineConfig.getSchedule());
            return true;
        }
        return false;
    }
}
