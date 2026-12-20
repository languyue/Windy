package com.zj.client.handler.feature.executor;

import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.event.payload.ExecuteRecordPayload;
import com.zj.contract.event.payload.FeatureHistoryPayload;
import com.zj.client.handler.feature.executor.invoker.IAsyncExecuteListener;
import com.zj.client.handler.feature.executor.invoker.strategy.ExecuteStrategyFactory;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.contract.model.feature.exec.FeatureExecuteParam;
import com.zj.client.handler.notify.ITaskExecutionNotify;
import com.zj.client.utils.ExceptionUtils;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.enums.TemplateType;
import com.zj.common.enums.TestStageType;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.OrikaUtil;
import com.zj.plugin.loader.ExecuteDetailVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Slf4j
@Component
public class FeatureExecutorImpl implements IFeatureExecutor {

    private final ExecuteStrategyFactory executeStrategyFactory;

    private final UniqueIdService uniqueIdService;

    private final ITaskExecutionNotify resultEventNotify;

    private final Executor externalIoPool;

    public FeatureExecutorImpl(
            ExecuteStrategyFactory executeStrategyFactory, UniqueIdService uniqueIdService,
            ITaskExecutionNotify resultEventNotify, @Qualifier("externalIoPool") Executor externalIoPool) {
        this.executeStrategyFactory = executeStrategyFactory;
        this.uniqueIdService = uniqueIdService;
        this.resultEventNotify = resultEventNotify;
        this.externalIoPool = externalIoPool;
    }

    @Override
    public void execute(FeatureExecuteParam featureParam) {
        String historyId = uniqueIdService.getUniqueId();
        FeatureHistoryPayload featureHistory = saveFeatureHistory(featureParam.getFeatureId(), historyId,
                featureParam.getTaskRecordId());

        CompletableFuture.runAsync(() -> {
            //1 根据用户的选择先排序执行点
            List<ExecutePointVo> executePoints = featureParam.getExecutePointList().stream()
                    .sorted(Comparator.comparing(ExecutePointVo::getSortOrder)).collect(Collectors.toList());

            AtomicInteger status = new AtomicInteger(ProcessStatus.SUCCESS.getType());
            AtomicInteger asyncFailStatus = new AtomicInteger(0);
            AtomicInteger pendingAsyncCount = new AtomicInteger(0);
            AtomicBoolean mainFlowDone = new AtomicBoolean(false);
            AtomicBoolean resultSubmitted = new AtomicBoolean(false);
            FeatureExecuteContext featureExecuteContext = new FeatureExecuteContext();
            featureExecuteContext.bindMap(featureParam.getExecuteContext());
            featureExecuteContext.setHistoryId(historyId);
            Map<String, Object> globalContext = new ConcurrentHashMap<>();
            CountDownLatch countDownLatch = null;

            //5 用例最终结果待主流程结束且异步分支完成后统一上报一次，避免异步分支提前将用例状态更新为成功
            Runnable submitFeatureResult = () -> {
                if (!mainFlowDone.get()) {
                    return;
                }
                int mainStatus = status.get();
                int asyncFail = asyncFailStatus.get();
                ProcessStatus mainProcessStatus = ProcessStatus.exchange(mainStatus);
                boolean mainFail = Objects.nonNull(mainProcessStatus) && mainProcessStatus.isFailStatus();
                //主流程失败直接上报失败；主流程成功时需要等所有异步分支执行完成
                if (!mainFail && asyncFail == 0 && pendingAsyncCount.get() > 0) {
                    return;
                }
                int finalStatus = mainFail ? mainStatus
                        : (asyncFail == 0 ? ProcessStatus.SUCCESS.getType() : asyncFail);
                if (!resultSubmitted.compareAndSet(false, true)) {
                    return;
                }

                featureHistory.setExecuteStatus(finalStatus);
                TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(featureParam.getTaskRecordId())
                        .notifyType(NotifyType.UPDATE_FEATURE_HISTORY)
                        .masterIP(featureParam.getMasterIp())
                        .logId(featureParam.getLogId())
                        .status(ProcessStatus.exchange(finalStatus))
                        .context(globalContext)
                        .params(featureHistory);
                resultEventNotify.submit(resultEvent);
            };

            //异步执行点完成回调：汇总异步分支状态并释放等待计数
            IAsyncExecuteListener asyncExecuteListener = asyncStatus -> {
                ProcessStatus processStatus = ProcessStatus.exchange(asyncStatus);
                if (Objects.nonNull(processStatus) && processStatus.isFailStatus()) {
                    asyncFailStatus.compareAndSet(0, asyncStatus);
                }
                pendingAsyncCount.decrementAndGet();
                submitFeatureResult.run();
            };
            for (ExecutePointVo executePoint : executePoints) {
                waitIFExistAsyncPoint(countDownLatch);
                ExecuteRecordPayload executeRecord = new ExecuteRecordPayload();
                String recordId = uniqueIdService.getUniqueId();
                executeRecord.setExecuteRecordId(recordId);
                executeRecord.setHistoryId(historyId);
                long pointStartTime = System.currentTimeMillis();
                boolean asyncPoint = Objects.equals(executePoint.getExecuteType(), TemplateType.THREAD.getType());
                IAsyncExecuteListener pointAsyncListener = null;
                try {
                    //2 使用策略类执行用例
                    featureExecuteContext.setRecordId(recordId);
                    featureExecuteContext.setLogId(featureParam.getLogId());

                    //如果是异步执行模版就需要添加countDown，保证后续任务是串行执行
                    if (asyncPoint) {
                        countDownLatch = new CountDownLatch(1);
                        featureExecuteContext.setCountDownLatch(countDownLatch);
                        pendingAsyncCount.incrementAndGet();
                        pointAsyncListener = onceAsyncExecuteListener(asyncExecuteListener);
                    }
                    List<FeatureResponse> responses = asyncPoint
                            ? executeStrategyFactory.execute(executePoint, featureExecuteContext, pointAsyncListener)
                            : executeStrategyFactory.execute(executePoint, featureExecuteContext);
                    executeRecord.setStatus(judgeRecordStatus(responses));
                    executeRecord.setRecordResult(responses);

                    Map<String, Object> pointGlobalContext =
                            responses.stream().map(FeatureResponse::getContext).filter(Objects::nonNull)
                                    .flatMap(map -> map.entrySet().stream())
                                    .filter(entry -> Objects.nonNull(entry.getValue()))
                                    .collect(Collectors.toMap(Map.Entry::getKey, Map.Entry::getValue));
                    globalContext.putAll(pointGlobalContext);
                } catch (Exception e) {
                    log.error("execute error", e);
                    FeatureResponse featureResponse = createFailResponse(executePoint, e, pointStartTime);
                    executeRecord.setStatus(ProcessStatus.FAIL.getType());
                    executeRecord.setRecordResult(Collections.singletonList(featureResponse));
                    if (Objects.nonNull(pointAsyncListener)) {
                        //异步执行点未成功投递时补偿完成回调，避免用例结果一直等待异步分支
                        pointAsyncListener.onAsyncExecuteComplete(ProcessStatus.FAIL.getType());
                    }
                } finally {
                    //3 保存执行点记录
                    saveRecord(featureParam, executePoint, executeRecord);
                }

                if (Objects.equals(executeRecord.getStatus(), ProcessStatus.FAIL.getType())) {
                    log.warn("execute feature error featureId= {}", executePoint.getFeatureId());
                    status.set(executeRecord.getStatus());

                    //只有非清理阶段的执行点执行失败才需要清理
                    if(!Objects.equals(executePoint.getTestStage(), TestStageType.CLEAN.getType())){
                        //如果用例执行异常，那么执行一下清理阶段的用例，减少测试环境的脏数据
                        cleanFeatureDirtyDataAsync(executePoints, featureExecuteContext);
                    }
                    break;
                }
            }

            //4 主流程结束，尝试上报用例最终结果（存在未完成异步分支时延迟到异步完成回调再上报）
            mainFlowDone.set(true);
            submitFeatureResult.run();
        }, externalIoPool);
    }

    /**
     * 异步执行清理动作
     */
    private void cleanFeatureDirtyDataAsync(List<ExecutePointVo> executePoints,
                                            FeatureExecuteContext featureExecuteContext) {
        List<ExecutePointVo> cleanPoints =
                executePoints.stream().filter(executePoint -> Objects.equals(executePoint.getTestStage(),
                        TestStageType.CLEAN.getType())).collect(Collectors.toList());
        if (CollectionUtils.isEmpty(cleanPoints)) {
            log.info("clean stage points is empty, not clean");
            return;
        }
        FeatureExecuteContext newContext = OrikaUtil.convert(featureExecuteContext, FeatureExecuteContext.class);
        log.info("start run clean stage points");
        try {
            CompletableFuture.runAsync(() -> cleanPoints.forEach(executePoint -> {
                try {
                    log.info("start execute clean stage point={}", executePoint.getExecutorUnit().getName());
                    executeStrategyFactory.execute(executePoint, newContext);
                } catch (Exception e) {
                    log.debug("execute clean stage point error {}", e.getMessage());
                }
            }), externalIoPool);
        } catch (TaskRejectedException e) {
            //清理是尽力而为，池满被拒绝时不能影响主流程的结果上报
            log.warn("clean stage task rejected, skip clean recordId={}", newContext.getRecordId());
        }
    }

    /**
     * 保证异步执行点完成回调只触发一次，避免投递失败的补偿回调与异步线程回调重复计数
     */
    private IAsyncExecuteListener onceAsyncExecuteListener(IAsyncExecuteListener delegate) {
        AtomicBoolean completed = new AtomicBoolean(false);
        return status -> {
            if (completed.compareAndSet(false, true)) {
                delegate.onAsyncExecuteComplete(status);
            }
        };
    }

    /**
     * 上个任务是异步任务的需要等上个任务执行之后再开始下一个避免异步任务错误后续任务的处理的结果
     */
    private void waitIFExistAsyncPoint(CountDownLatch countDownLatch) {
        if (Objects.isNull(countDownLatch) || countDownLatch.getCount() < 1) {
            return;
        }
        try {
            countDownLatch.await(5, TimeUnit.MINUTES);
        } catch (InterruptedException ignore) {
            log.info("async task not trigger,continue execute next task");
        }
    }

    public static Integer judgeRecordStatus(List<FeatureResponse> responses) {
        if (CollectionUtils.isEmpty(responses)) {
            return ProcessStatus.FAIL.getType();
        }
        boolean processing = responses.stream().anyMatch(FeatureResponse::isProcessing);
        if (processing) {
            return ProcessStatus.RUNNING.getType();
        }
        boolean allSuccess = responses.stream().allMatch(FeatureResponse::isSuccess);
        return allSuccess ? ProcessStatus.SUCCESS.getType() : ProcessStatus.FAIL.getType();
    }

    private void saveRecord(FeatureExecuteParam featureParam, ExecutePointVo executePoint,
                            ExecuteRecordPayload executeRecord) {
        executeRecord.setExecutePointId(executePoint.getPointId());
        executeRecord.setExecutePointName(executePoint.getDescription());
        executeRecord.setExecuteType(executePoint.getExecuteType());
        executeRecord.setCreateTime(System.currentTimeMillis());
        executeRecord.setTestStage(executePoint.getTestStage());
        TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(executeRecord.getExecuteRecordId())
                .notifyType(NotifyType.CREATE_EXECUTE_POINT_RECORD)
                .masterIP(featureParam.getMasterIp())
                .clientIp(IpUtils.getLocalIP())
                .logId(featureParam.getLogId())
                .status(ProcessStatus.exchange(executeRecord.getStatus())).params(executeRecord);
        resultEventNotify.submit(resultEvent);
    }

    public FeatureHistoryPayload saveFeatureHistory(String featureId, String historyId, String taskId) {
        FeatureHistoryPayload featureHistory = new FeatureHistoryPayload();
        featureHistory.setFeatureId(featureId);
        featureHistory.setExecuteStatus(ProcessStatus.RUNNING.getType());
        featureHistory.setHistoryId(historyId);
        featureHistory.setRecordId(taskId);
        featureHistory.setCreateTime(System.currentTimeMillis());

        TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(historyId)
                .notifyType(NotifyType.CREATE_FEATURE_HISTORY)
                .status(ProcessStatus.RUNNING).params(featureHistory);
        resultEventNotify.submit(resultEvent);
        return featureHistory;
    }

    private FeatureResponse createFailResponse(ExecutePointVo executePoint, Exception e, long startTime) {
        ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
        executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
        executeDetailVo.setStatus(false);
        FeatureResponse featureResponse = new FeatureResponse();
        featureResponse.setPointId(executePoint.getPointId());
        if (Objects.nonNull(executePoint.getExecutorUnit())) {
            featureResponse.setName(executePoint.getExecutorUnit().getName());
        }
        featureResponse.setStartTime(startTime);
        featureResponse.setExecuteDetailVo(executeDetailVo);
        return featureResponse;
    }
}
