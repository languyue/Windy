package com.zj.master.dispatch.pipeline;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.Subscribe;
import com.zj.common.enums.DispatchType;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.common.utils.IpUtils;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.master.dispatch.DispatchMetrics;
import com.zj.master.dispatch.listener.IStopEventListener;
import com.zj.master.dispatch.listener.InternalEvent;
import com.zj.master.dispatch.pipeline.intercept.INodeExecuteInterceptor;
import com.zj.master.entity.vo.NodeStatusChange;
import com.zj.contract.model.pipeline.node.RequestContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/9
 */
@Slf4j
@Component
public class PipelineExecuteProxy implements IStopEventListener {

    public static final String TASK_DONE_TIPS = "no task need run";
    private final Executor executorService;
    private final INodeRecordCommandRepository nodeRecordRepository;
    private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
    private final PipelineEndProcessor pipelineEndProcessor;
    private final List<INodeExecuteInterceptor> interceptors;
    private final IClientInvoker clientInvoker;
    private final DispatchMetrics dispatchMetrics;

    private final Map<String, PipelineTask> pipelineTaskMap = new ConcurrentHashMap<>();

    /**
     * 每条流水线当前已下发、等待终态回调的节点数。节点下发前 +1、进入终态后 -1，
     * 与 queue 中剩余的待分发节点数互补，合起来才是 master 上真实的在途任务量
     */
    private final Map<String, AtomicInteger> inFlightByHistory = new ConcurrentHashMap<>();

    public PipelineExecuteProxy(@Qualifier("pipelineExecutorPool") Executor executorService,
                                INodeRecordCommandRepository nodeRecordRepository,
                                IPipelineHistoryCommandRepository pipelineHistoryRepository,
                                PipelineEndProcessor pipelineEndProcessor, List<INodeExecuteInterceptor> interceptors
            , IClientInvoker clientInvoker, DispatchMetrics dispatchMetrics) {
        this.executorService = executorService;
        this.nodeRecordRepository = nodeRecordRepository;
        this.pipelineHistoryRepository = pipelineHistoryRepository;
        this.pipelineEndProcessor = pipelineEndProcessor;
        this.interceptors = interceptors.stream()
                .sorted(Comparator.comparing(INodeExecuteInterceptor::sort)).collect(Collectors.toList());
        this.clientInvoker = clientInvoker;
        this.dispatchMetrics = dispatchMetrics;
    }

    public void runTask(PipelineTask pipelineTask) {
        log.info("start run task historyId={} pipelineId={} taskNodeSize={}", pipelineTask.getHistoryId(),
            pipelineTask.getPipelineId(),
            Objects.isNull(pipelineTask.getTaskNodes()) ? 0 : pipelineTask.getTaskNodes().size());
        pipelineTaskMap.put(pipelineTask.getHistoryId(), pipelineTask);
        runTaskNodeFromPipeline(pipelineTask);
    }

    private void runTaskNodeFromPipeline(PipelineTask pipelineTask) {
        TaskNode taskNode = pollAndCheckTask(pipelineTask);
        if (Objects.isNull(taskNode)) {
            return;
        }
        incrementInFlight(taskNode.getHistoryId());
        try {
            CompletableFuture.supplyAsync(() -> {
                String logId = pipelineTask.getLogId();
                dispatchMetrics.recordAttempt();
                long startMs = System.currentTimeMillis();
                taskNode.setLogId(logId);
                taskNode.setDispatchType(DispatchType.PIPELINE.name());
                taskNode.setMasterIp(IpUtils.getLocalIP());

                //进入新节点即代表进入该节点所属阶段，用于历史展示当前阶段
                if (Objects.nonNull(taskNode.getStageId())) {
                    pipelineHistoryRepository.updateCurrentStage(taskNode.getHistoryId(),
                            taskNode.getStageId());
                }

                interceptBefore(taskNode);

                boolean dispatchResult = clientInvoker.runPipelineTask(taskNode, taskNode.isRequestSingle(),
                        taskNode.getSingleClientIp());
                if (!dispatchResult) {
                    log.info("dispatch pipeline task to client fail logId={}", logId);
                    dispatchMetrics.recordFailure();
                    decrementInFlight(taskNode.getHistoryId());
                    //todo 这个地方需要将错误描述添加进来，否则控制台不知道什原因
                    NodeStatusChange change = buildStatusChange(pipelineTask, taskNode.getHistoryId(),
                            taskNode.getNodeId(), ProcessStatus.FAIL);
                    pipelineEndProcessor.statusChange(change);
                    return null;
                }
                dispatchMetrics.recordSuccess(System.currentTimeMillis() - startMs);
                return taskNode;
            }, executorService).whenComplete((node, e) -> {
                String recordId = Optional.ofNullable(node).map(TaskNode::getRecordId).orElse(TASK_DONE_TIPS);
                log.info("complete trigger action recordId = {}", recordId);
            }).exceptionally(e -> {
                log.error("handle task error", e);
                dispatchMetrics.recordFailure();
                decrementInFlight(taskNode.getHistoryId());
                //todo 这个地方需要将错误描述添加进来，否则控制台不知道什原因
                NodeStatusChange change = buildStatusChange(pipelineTask, taskNode.getHistoryId(),
                        taskNode.getNodeId(), ProcessStatus.FAIL);
                pipelineEndProcessor.statusChange(change);
                return null;
            });
        } catch (RuntimeException e) {
            //线程池拒绝等同步异常：该节点从未下发，需要同步回退在途计数并记失败
            dispatchMetrics.recordFailure();
            decrementInFlight(taskNode.getHistoryId());
            throw e;
        }
    }

    private void interceptBefore(TaskNode taskNode) {
        interceptors.forEach(interceptor -> {
            try {
                interceptor.beforeExecute(taskNode);
            } catch (Exception e) {
                log.error("intercept before", e);
            }
        });
    }


    private TaskNode pollAndCheckTask(PipelineTask pipelineTask) {
        LinkedBlockingQueue<TaskNode> taskNodeQueue = pipelineTask.getTaskNodes();
        TaskNode taskNode = taskNodeQueue.poll();
        if (Objects.isNull(taskNode)) {
            log.info("can not find pipeline task node");
            return null;
        }

        PipelineHistoryBO pipelineHistory = pipelineHistoryRepository.getPipelineHistory(
                taskNode.getHistoryId());
        if (Objects.isNull(pipelineHistory) || ProcessStatus.isCompleteStatus(
                pipelineHistory.getPipelineStatus())) {
            log.info("can not find pipeline history or history has done. historyId={}",
                    taskNode.getHistoryId());
            return null;
        }
        return taskNode;
    }


    public void statusChange(NodeRecordBO nodeRecord) {
        //1 获取流水线关联的任务
        PipelineTask pipelineTask = pipelineTaskMap.get(nodeRecord.getHistoryId());
        if (Objects.isNull(pipelineTask)) {
            log.info("not find Pipeline task historyId={}", nodeRecord.getHistoryId());
            return;
        }

        //2 节点执行完成是否触发整个流水线结束
        NodeRecordBO nodeRecordBO = nodeRecordRepository.getRecordById(nodeRecord.getRecordId());
        NodeStatusChange statusChange = buildStatusChange(pipelineTask, nodeRecord.getHistoryId(),
                nodeRecordBO.getNodeId(), ProcessStatus.exchange(nodeRecord.getStatus()));
        pipelineEndProcessor.statusChange(statusChange);

        //3 继续递归执行下一个任务
        if (ProcessStatus.isCompleteStatus(nodeRecord.getStatus())) {
            //当前节点进入终态，释放在途计数；下一个节点开始下发时会重新计入
            decrementInFlight(nodeRecord.getHistoryId());
            runTaskNodeFromPipeline(pipelineTask);
        }
    }

    @Override
    public LogType supportType() {
        return LogType.PIPELINE;
    }

    @Override
    @Subscribe
    @AllowConcurrentEvents
    public void stopEvent(InternalEvent event) {
        if (!Objects.equals(supportType(), event.getLogType())) {
            return;
        }

        //如果是判断是否当前实例在执行流水线任务
        String historyId = event.getTargetId();
        PipelineTask pipelineTask = pipelineTaskMap.get(historyId);
        if (Objects.nonNull(pipelineTask)) {
            pipelineTaskMap.remove(historyId);
        }
        inFlightByHistory.remove(historyId);

        pipelineHistoryRepository.updateStatus(historyId, ProcessStatus.STOP);
        nodeRecordRepository.updateRunningNodeStatus(historyId, ProcessStatus.STOP);

        //只有流水线的执行才需要通知到client
        StopDispatch stopDispatch = new StopDispatch();
        stopDispatch.setLogType(event.getLogType());
        stopDispatch.setTargetId(historyId);
        clientInvoker.stopTaskLoopQuery(stopDispatch);
        log.info("stop pipeline task historyId={}", historyId);
    }

    public boolean isExitTask(String sourceRecordId) {
        return pipelineTaskMap.containsKey(sourceRecordId);
    }

    private NodeStatusChange buildStatusChange(PipelineTask pipelineTask, String historyId,
                                               String nodeId, ProcessStatus status) {
        return NodeStatusChange.builder().historyId(historyId).nodeId(nodeId).processStatus(status)
                .logId(pipelineTask.getLogId()).pipelineId(pipelineTask.getPipelineId()).build();
    }

    public Integer getTaskSize() {
        return pipelineTaskMap.values().stream().mapToInt(task -> task.getTaskNodes().size()).sum();
    }

    /**
     * 当前已下发、等待回调的在途节点总数
     */
    public Integer getRunningNodeCount() {
        return inFlightByHistory.values().stream().mapToInt(AtomicInteger::get).sum();
    }

    private void incrementInFlight(String historyId) {
        if (Objects.isNull(historyId)) {
            return;
        }
        inFlightByHistory.computeIfAbsent(historyId, key -> new AtomicInteger()).incrementAndGet();
    }

    private void decrementInFlight(String historyId) {
        if (Objects.isNull(historyId)) {
            return;
        }
        AtomicInteger counter = inFlightByHistory.get(historyId);
        if (Objects.isNull(counter)) {
            return;
        }
        if (counter.decrementAndGet() <= 0) {
            inFlightByHistory.remove(historyId, counter);
        }
    }
}
