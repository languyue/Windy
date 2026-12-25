package com.zj.client.handler.pipeline.executer;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.Subscribe;
import com.zj.contract.event.payload.NodeRecordPayload;
import com.zj.client.handler.notify.ITaskExecutionNotify;
import com.zj.client.handler.pipeline.executer.notify.IPipelineStatusListener;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.enums.ExecuteType;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.TraceUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * @author guyuelan
 * @since 2023/5/9
 */
@Slf4j
@Component
public class ExecuteProxy implements IPipelineStatusListener {

    /**
     * 触发线程会同步阻塞到远端返回的节点类型：部署要等脚本跑完，合并要等 git 拉取与推送
     */
    private static final Set<String> LONG_RUNNING_TYPES = new HashSet<>(Arrays.asList(
            ExecuteType.DEPLOY.name(), ExecuteType.MERGE.name()));

    private final NodeExecutor nodeExecutor;
    private final ITaskExecutionNotify resultEventNotify;
    private final NodeDispatchGuard dispatchGuard;
    private final Executor pipelineExecutor;
    private final Executor longRunningExecutor;

    public ExecuteProxy(NodeExecutor nodeExecutor, ITaskExecutionNotify resultEventNotify,
                        NodeDispatchGuard dispatchGuard,
                        @Qualifier("pipelinePool") Executor pipelineExecutor,
                        @Qualifier("longRunningPool") Executor longRunningExecutor) {
        this.nodeExecutor = nodeExecutor;
        this.resultEventNotify = resultEventNotify;
        this.dispatchGuard = dispatchGuard;
        this.pipelineExecutor = pipelineExecutor;
        this.longRunningExecutor = longRunningExecutor;
    }

    /**
     * 流水线的执行应该是每个节点做为一个任务，这样就可以充分使用client的扩展性
     */
    public void runNode(TaskNode taskNode) {
        if (Objects.isNull(taskNode)) {
            return;
        }
        if (!dispatchGuard.tryAcquire(taskNode)) {
            return;
        }

        String traceId = TraceUtils.getTraceId();
        Executor executor = selectExecutor(taskNode);
        try {
            CompletableFuture.supplyAsync(() -> {
                nodeExecutor.runNodeTask(taskNode.getHistoryId(), taskNode);
                return taskNode.getRecordId();
            }, executor).whenComplete((recordId, e) -> log.info("complete trigger action recordId={} traceId={}",
                    recordId, traceId));
        } catch (RuntimeException e) {
            //池满被拒时节点根本没开始执行，必须放开去重标识，
            //否则 master 侧的重试会被当成重复投递而永久跳过这个节点
            dispatchGuard.release(taskNode);
            throw e;
        }
    }

    /**
     * 部署与合并在编排池里会把后续节点的投递全部堵在队列上，所以按节点类型分流到长任务池
     */
    private Executor selectExecutor(TaskNode taskNode) {
        if (Objects.isNull(taskNode) || Objects.isNull(taskNode.getExecuteType())) {
            return pipelineExecutor;
        }
        return LONG_RUNNING_TYPES.contains(taskNode.getExecuteType()) ? longRunningExecutor : pipelineExecutor;
    }

    @Override
    @Subscribe
    @AllowConcurrentEvents
    public void statusChange(PipelineStatusEvent event) {
        log.info("receive event bus notify node={} recordId={} processStatus={} ", event.getTaskNode().getNodeId(),
                event.getTaskNode().getRecordId(), event.getProcessStatus());
        TaskNode taskNode = event.getTaskNode();
        //节点已到终态，放开去重标识，让失败重试等后续投递能重新执行
        dispatchGuard.release(taskNode);
        //如果节点配置跳过，则修改状态为IGNORE
        ProcessStatus processStatus = event.getProcessStatus();
        if (processStatus.isFailStatus() && taskNode.getNodeConfig().isIgnoreError()) {
            processStatus = ProcessStatus.IGNORE_FAIL;
        }

        NodeRecordPayload nodeRecord = new NodeRecordPayload();
        nodeRecord.setRecordId(taskNode.getRecordId());
        nodeRecord.setNodeId(taskNode.getNodeId());
        nodeRecord.setHistoryId(taskNode.getHistoryId());
        //消息列表可能是上游缓存的同一个引用，入队后会被异步序列化，
        //这里统一做快照，避免与追加日志的线程并发修改
        nodeRecord.setResult(Objects.isNull(event.getErrorMsg()) ? null
                : new ArrayList<>(event.getErrorMsg()));

        TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(taskNode.getRecordId())
                .notifyType(NotifyType.UPDATE_NODE_RECORD)
                .status(processStatus)
                .logId(taskNode.getLogId())
                .executeType(taskNode.getExecuteType())
                .params(nodeRecord)
                .clientIp(IpUtils.getLocalIP())
                .masterIP(taskNode.getMasterIp())
                .context(event.getContext());
        resultEventNotify.submit(resultEvent);
    }
}
