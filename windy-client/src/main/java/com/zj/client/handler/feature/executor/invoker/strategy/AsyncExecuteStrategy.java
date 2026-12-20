package com.zj.client.handler.feature.executor.invoker.strategy;

import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.event.payload.ExecuteRecordPayload;
import com.zj.client.handler.feature.executor.FeatureExecutorImpl;
import com.zj.client.handler.feature.executor.compare.CompareHandler;
import com.zj.client.handler.feature.executor.interceptor.InterceptorProxy;
import com.zj.client.handler.feature.executor.invoker.IAsyncExecuteListener;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.client.handler.notify.ITaskExecutionNotify;
import com.zj.client.utils.ExceptionUtils;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.model.feature.ExecutePointDto;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.enums.TemplateType;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.OrikaUtil;
import com.zj.plugin.loader.ExecuteDetailVo;
import com.zj.plugin.loader.IAsyncNotifyListener;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

@Slf4j
@Component
public class AsyncExecuteStrategy extends BaseExecuteStrategy{

    private final Executor executor;
    private final ITaskExecutionNotify resultEventNotify;

    protected AsyncExecuteStrategy(InterceptorProxy interceptorProxy, List<IExecuteInvoker> executeInvokers,
                                   CompareHandler compareHandler, ITaskExecutionNotify resultEventNotify,  @Qualifier(
                                           "externalIoPool") Executor executor) {
        super(interceptorProxy, executeInvokers, compareHandler);
        this.resultEventNotify = resultEventNotify;
        this.executor = executor;
    }


    @Override
    public List<TemplateType> getType() {
        return Collections.singletonList(TemplateType.THREAD);
    }

    @Override
    public List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext) {
        return execute(executePoint, featureExecuteContext, null);
    }

    @Override
    public List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext,
                                         IAsyncExecuteListener asyncExecuteListener) {
        Map<String, Object> currentContext = featureExecuteContext.toMap();
        log.info("start execute AsyncExecuteStrategy recordId={} contextSize={}",
            featureExecuteContext.getRecordId(), currentContext.size());
        ExecutorUnit executorUnit = executePoint.getExecutorUnit();
        String timeout = executorUnit.getMethod();
        long startTime = System.currentTimeMillis();
        List<ExecutePointDto> executePoints = executorUnit.getExecutePoints();
        FeatureExecuteContext newContext = OrikaUtil.convert(featureExecuteContext, FeatureExecuteContext.class);
        //异步执行点只投递一次任务：以前在池线程里再向同一个池提交子任务再 await，
        //并发一上来就是池内互等，且 await 超时后也只打一行日志，没有任何兜底动作
        executor.execute(() -> {
            int finalStatus = ProcessStatus.FAIL.getType();
            try {
                List<FeatureResponse> responses = new ArrayList<>();
                if (CollectionUtils.isNotEmpty(executePoints)) {
                    responses = executePoints.stream().map(executePointDto -> {
                        long itemStartTime = System.currentTimeMillis();
                        try {
                            ExecutePointVo point = toExecutePoint(executePointDto);
                            return executeFeature(newContext, point, () -> releaseWaitIfNeed(featureExecuteContext));
                        } catch (Exception e) {
                            log.info("thread execute error", e);
                            ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
                            executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
                            executeDetailVo.getResponseDetailVo().setProcessStatus(ProcessStatus.FAIL.getType());
                            FeatureResponse featureResponse = new FeatureResponse();
                            featureResponse.setExecuteDetailVo(executeDetailVo);
                            featureResponse.setStatus(ProcessStatus.FAIL.getType());
                            featureResponse.setName(executePointDto.getExecutorUnit().getName());
                            featureResponse.setStartTime(itemStartTime);
                            return featureResponse;
                        }
                    }).collect(Collectors.toList());
                }
                //执行点已结束（包括没配置执行点的情况），不能把后续执行点空等 5 分钟
                releaseWaitIfNeed(featureExecuteContext);
                finalStatus = notifyAsyncRecordResult(newContext, responses);
                log.info("async notify complete recordId={}", newContext.getRecordId());
            } catch (Exception e) {
                log.error("AsyncExecuteStrategy feature execute error recordId={}", newContext.getRecordId(), e);
                releaseWaitIfNeed(featureExecuteContext);
                finalStatus = notifyError(newContext, ExceptionUtils.getSimplifyError(e), timeout, startTime);
            } finally {
                //先提交执行点更新事件再回调用例主流程，保证记录先落库
                if (Objects.nonNull(asyncExecuteListener)) {
                    asyncExecuteListener.onAsyncExecuteComplete(finalStatus);
                }
            }
        });

        return executePoints.stream().map(point -> {
            ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
            executeDetailVo.addRequestInfo("timeout", timeout);
            executeDetailVo.setErrorMessage("异步任务执行中");
            executeDetailVo.getResponseDetailVo().setProcessStatus(ProcessStatus.RUNNING.getType());
            FeatureResponse featureResponse = new FeatureResponse();
            featureResponse.setExecuteDetailVo(executeDetailVo);
            featureResponse.setStatus(ProcessStatus.RUNNING.getType());
            featureResponse.setName(point.getExecutorUnit().getName());
            featureResponse.setStartTime(startTime);
            return featureResponse;
        }).collect(Collectors.toList());
    }

    private void releaseWaitIfNeed(FeatureExecuteContext featureExecuteContext) {
        CountDownLatch asyncCount = featureExecuteContext.getCountDownLatch();
        if (Objects.nonNull(asyncCount) && asyncCount.getCount() > 0){
            log.info("find count down release wait");
            asyncCount.countDown();
        }
    }

    private int notifyError(FeatureExecuteContext featureExecuteContext, String errorMessage, String timeout,
                             long startTime) {
        ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
        executeDetailVo.addRequestInfo("timeout", timeout);
        executeDetailVo.setErrorMessage(errorMessage);
        executeDetailVo.setStatus(false);
        FeatureResponse featureResponse = new FeatureResponse();
        featureResponse.setExecuteDetailVo(executeDetailVo);
        featureResponse.setStatus(ProcessStatus.FAIL.getType());
        featureResponse.setStartTime(startTime);
        return notifyAsyncRecordResult(featureExecuteContext, Collections.singletonList(featureResponse));
    }

    private int notifyAsyncRecordResult(FeatureExecuteContext featureExecuteContext, List<FeatureResponse> responses) {
        ExecuteRecordPayload executeRecord = new ExecuteRecordPayload();
        executeRecord.setHistoryId(featureExecuteContext.getHistoryId());
        executeRecord.setExecuteType(TemplateType.THREAD.getType());
        executeRecord.setExecuteRecordId(featureExecuteContext.getRecordId());
        executeRecord.setRecordResult(responses);
        int status = FeatureExecutorImpl.judgeRecordStatus(responses);
        executeRecord.setStatus(status);
        TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(featureExecuteContext.getRecordId())
                .notifyType(NotifyType.UPDATE_EXECUTE_POINT_RECORD)
                .clientIp(IpUtils.getLocalIP())
                .logId(featureExecuteContext.getLogId())
                .params(executeRecord);
        resultEventNotify.submit(resultEvent);
        return status;
    }
}
