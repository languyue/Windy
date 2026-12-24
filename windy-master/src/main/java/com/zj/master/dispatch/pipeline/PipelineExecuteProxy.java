package com.zj.master.dispatch.pipeline;

import com.google.common.eventbus.AllowConcurrentEvents;
import com.google.common.eventbus.Subscribe;
import com.zj.common.enums.DispatchType;
import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.rpc.IConsoleInvoker;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.repository.log.IDispatchLogQueryRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.master.dispatch.DispatchMetrics;
import com.zj.master.dispatch.MasterAddressResolver;
import com.zj.master.dispatch.listener.IStopEventListener;
import com.zj.master.dispatch.listener.InternalEvent;
import com.zj.master.dispatch.listener.InternalEventFactory;
import com.zj.master.dispatch.pipeline.intercept.INodeExecuteInterceptor;
import com.zj.master.dispatch.pipeline.recovery.ClientInstance;
import com.zj.master.dispatch.pipeline.recovery.ClientInstanceDirectory;
import com.zj.master.dispatch.pipeline.recovery.InFlightNodeRegistry;
import com.zj.master.entity.enums.EventType;
import com.zj.master.entity.vo.NodeStatusChange;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * 流水线节点执行代理。
 *
 * <p>调度规则：勾选并行的节点在流水线启动时立即下发，不等待前序节点；
 * 串行节点等待编排顺序中排在其前面的所有节点（串行+并行）都进入终态后才下发。
 * 任一节点失败时默认 fail-fast：停止其他运行中的节点并阻止后续节点下发。</p>
 *
 * @author guyuelan
 * @since 2023/5/9
 */
@Slf4j
@Component
public class PipelineExecuteProxy implements IStopEventListener {

    public static final String TASK_DONE_TIPS = "no task need run";
    private static final String PR_NODE_DEFAULT_WAITING_MSG = "等待PR状态同步";
    private final Executor executorService;
    private final INodeRecordCommandRepository nodeRecordRepository;
    private final IPipelineHistoryCommandRepository pipelineHistoryRepository;
    private final PipelineEndProcessor pipelineEndProcessor;
    private final List<INodeExecuteInterceptor> interceptors;
    private final IClientInvoker clientInvoker;
    private final DispatchMetrics dispatchMetrics;
    private final ISubDispatchLogCommandRepository subDispatchLogRepository;
    private final IDispatchLogQueryRepository dispatchLogRepository;
    private final IConsoleInvoker consoleInvoker;
    private final UniqueIdService uniqueIdService;
    private final MasterAddressResolver masterAddressResolver;
    private final InFlightNodeRegistry inFlightNodeRegistry;
    private final ClientInstanceDirectory clientInstanceDirectory;

    private final Map<String, PipelineTask> pipelineTaskMap = new ConcurrentHashMap<>();

    /**
     * 每条流水线当前已下发、等待终态回调的节点数。节点下发前 +1、进入终态后 -1，
     * 与未下发的节点数互补，合起来才是 master 上真实的在途任务量
     */
    private final Map<String, AtomicInteger> inFlightByHistory = new ConcurrentHashMap<>();

    public PipelineExecuteProxy(@Qualifier("pipelineExecutorPool") Executor executorService,
                                INodeRecordCommandRepository nodeRecordRepository,
                                IPipelineHistoryCommandRepository pipelineHistoryRepository,
                                PipelineEndProcessor pipelineEndProcessor, List<INodeExecuteInterceptor> interceptors
            , IClientInvoker clientInvoker, DispatchMetrics dispatchMetrics,
                                ISubDispatchLogCommandRepository subDispatchLogRepository,
                                IDispatchLogQueryRepository dispatchLogRepository,
                                IConsoleInvoker consoleInvoker, UniqueIdService uniqueIdService,
                                MasterAddressResolver masterAddressResolver,
                                InFlightNodeRegistry inFlightNodeRegistry,
                                ClientInstanceDirectory clientInstanceDirectory) {
        this.executorService = executorService;
        this.nodeRecordRepository = nodeRecordRepository;
        this.pipelineHistoryRepository = pipelineHistoryRepository;
        this.pipelineEndProcessor = pipelineEndProcessor;
        this.interceptors = Objects.isNull(interceptors) ? Collections.emptyList() : interceptors.stream()
                .sorted(Comparator.comparing(INodeExecuteInterceptor::sort)).collect(Collectors.toList());
        this.clientInvoker = clientInvoker;
        this.dispatchMetrics = dispatchMetrics;
        this.subDispatchLogRepository = subDispatchLogRepository;
        this.dispatchLogRepository = dispatchLogRepository;
        this.consoleInvoker = consoleInvoker;
        this.uniqueIdService = uniqueIdService;
        this.masterAddressResolver = masterAddressResolver;
        this.inFlightNodeRegistry = inFlightNodeRegistry;
        this.clientInstanceDirectory = clientInstanceDirectory;
    }

    public void runTask(PipelineTask pipelineTask) {
        if (Objects.isNull(pipelineTask) || StringUtils.isBlank(pipelineTask.getHistoryId())) {
            return;
        }
        log.info("start run task historyId={} pipelineId={} taskNodeSize={}", pipelineTask.getHistoryId(),
            pipelineTask.getPipelineId(), pipelineTask.remainingCount());
        pipelineTaskMap.put(pipelineTask.getHistoryId(), pipelineTask);
        scheduleNext(pipelineTask);
    }

    /**
     * 按节点并行属性与前置节点完成情况调度可执行节点。
     * 并行节点不等待前序节点；串行节点必须等编排顺序中排在前面的所有节点都进入终态。
     */
    private void scheduleNext(PipelineTask pipelineTask) {
        synchronized (pipelineTask) {
            if (pipelineTask.isTerminated()
                    || pipelineTaskMap.get(pipelineTask.getHistoryId()) != pipelineTask) {
                return;
            }
            if (Objects.isNull(pipelineTask.getTaskNodes()) || pipelineTask.getTaskNodes().isEmpty()) {
                return;
            }
            List<TaskNode> nodes = new ArrayList<>(pipelineTask.getTaskNodes());
            for (int i = 0; i < nodes.size(); i++) {
                //下发过程中可能因同步失败或并发回调被终止，不能继续下发后续节点
                if (pipelineTask.isTerminated()) {
                    return;
                }
                TaskNode node = nodes.get(i);
                if (pipelineTask.isDispatched(node.getNodeId())) {
                    continue;
                }
                if (isParallel(node)) {
                    dispatchNode(pipelineTask, node);
                    continue;
                }
                if (allPredecessorsComplete(pipelineTask, nodes, i)) {
                    dispatchNode(pipelineTask, node);
                }
            }
        }
    }

    private boolean isParallel(TaskNode node) {
        return Boolean.TRUE.equals(node.getParallel());
    }

    private boolean allPredecessorsComplete(PipelineTask pipelineTask, List<TaskNode> nodes, int index) {
        for (int i = 0; i < index; i++) {
            TaskNode predecessor = nodes.get(i);
            if (!pipelineTask.isCompleted(predecessor.getNodeId())) {
                return false;
            }
        }
        return true;
    }

    private void dispatchNode(PipelineTask pipelineTask, TaskNode taskNode) {
        if (!pipelineTask.markDispatched(taskNode.getNodeId())) {
            return;
        }
        incrementInFlight(taskNode.getHistoryId());
        try {
            CompletableFuture.supplyAsync(() -> {
                if (pipelineTask.isTerminated()) {
                    return null;
                }
                String logId = pipelineTask.getLogId();
                dispatchMetrics.recordAttempt();
                long startMs = System.currentTimeMillis();
                taskNode.setLogId(logId);
                taskNode.setDispatchType(DispatchType.PIPELINE.name());
                taskNode.setMasterIp(masterAddressResolver.resolve());

                //进入新节点即代表进入该节点所属阶段，用于历史展示当前阶段
                if (Objects.nonNull(taskNode.getStageId())) {
                    pipelineHistoryRepository.updateCurrentStage(taskNode.getHistoryId(),
                            taskNode.getStageId());
                }

                //PR审核与PR合并走master直连console，不经过client节点
                if (isPrNode(taskNode)) {
                    dispatchMetrics.recordSuccess(System.currentTimeMillis() - startMs);
                    executePrNode(pipelineTask, taskNode);
                    return taskNode;
                }

                interceptBefore(taskNode);

                //显式选定目标 client 并记录实际落点，失联检测只信任这里记录的 clientIp
                ClientInstance targetClient = selectTargetClient(taskNode);
                String clientIp = Objects.nonNull(targetClient) ? targetClient.getIp()
                        : resolveFallbackClientIp(taskNode);
                String clientAddress = Objects.nonNull(targetClient) ? targetClient.getAddress() : null;
                inFlightNodeRegistry.register(taskNode, clientIp, clientAddress, taskNode.getRecordId(), false);

                boolean dispatchResult = dispatchToClient(taskNode, targetClient);
                if (!dispatchResult) {
                    log.info("dispatch pipeline task to client fail logId={}", logId);
                    dispatchMetrics.recordFailure();
                    handleDispatchFail(pipelineTask, taskNode);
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
                handleDispatchFail(pipelineTask, taskNode);
                return null;
            });
        } catch (RuntimeException e) {
            //线程池拒绝等同步异常：该节点从未下发，需要收尾为失败并阻止后续节点
            log.error("submit pipeline task error nodeId={}", taskNode.getNodeId(), e);
            dispatchMetrics.recordFailure();
            handleDispatchFail(pipelineTask, taskNode);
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

    private ClientInstance selectTargetClient(TaskNode taskNode) {
        if (Objects.isNull(clientInstanceDirectory)) {
            return null;
        }
        try {
            if (taskNode.isRequestSingle() && StringUtils.isNotBlank(taskNode.getSingleClientIp())) {
                return clientInstanceDirectory.findByIp(taskNode.getSingleClientIp());
            }
            return clientInstanceDirectory.selectOne();
        } catch (Exception e) {
            log.warn("select target client error, fallback to load balance nodeId={}", taskNode.getNodeId());
            return null;
        }
    }

    private String resolveFallbackClientIp(TaskNode taskNode) {
        return taskNode.isRequestSingle() ? taskNode.getSingleClientIp() : null;
    }

    private boolean dispatchToClient(TaskNode taskNode, ClientInstance targetClient) {
        if (Objects.nonNull(targetClient)) {
            return clientInvoker.runPipelineTaskToInstance(taskNode, targetClient.getAddress());
        }
        return clientInvoker.runPipelineTask(taskNode, taskNode.isRequestSingle(),
                taskNode.getSingleClientIp());
    }

    private void handleDispatchFail(PipelineTask pipelineTask, TaskNode taskNode) {
        synchronized (pipelineTask) {
            if (pipelineTask.isTerminated()) {
                return;
            }
            pipelineTask.setTerminated(true);
            pipelineTask.markCompleted(taskNode.getNodeId());
        }
        decrementInFlight(pipelineTask.getHistoryId());
        inFlightNodeRegistry.remove(taskNode.getHistoryId(), taskNode.getNodeId());
        pipelineEndProcessor.statusChange(buildStatusChange(pipelineTask, taskNode.getHistoryId(),
                taskNode.getNodeId(), ProcessStatus.FAIL));
        stopRunningNodesOnFail(pipelineTask, taskNode.getNodeId());
    }

    public void statusChange(NodeRecordBO nodeRecord) {
        if (Objects.isNull(nodeRecord) || StringUtils.isBlank(nodeRecord.getHistoryId())
                || !ProcessStatus.isCompleteStatus(nodeRecord.getStatus())) {
            return;
        }
        //1 获取流水线关联的任务
        PipelineTask pipelineTask = pipelineTaskMap.get(nodeRecord.getHistoryId());
        if (Objects.isNull(pipelineTask)) {
            log.info("not find Pipeline task historyId={}", nodeRecord.getHistoryId());
            return;
        }

        NodeRecordBO recordBO = nodeRecordRepository.getRecordById(nodeRecord.getRecordId());
        String nodeId = Objects.nonNull(recordBO) && StringUtils.isNotBlank(recordBO.getNodeId())
                ? recordBO.getNodeId() : nodeRecord.getNodeId();
        ProcessStatus processStatus = ProcessStatus.exchange(nodeRecord.getStatus());
        if (StringUtils.isBlank(nodeId) || Objects.isNull(processStatus)) {
            return;
        }

        boolean failFast = false;
        synchronized (pipelineTask) {
            if (pipelineTask.isTerminated()) {
                log.info("pipeline already terminated historyId={} nodeId={}",
                        nodeRecord.getHistoryId(), nodeId);
                return;
            }
            //同一节点的终态回调可能被webhook与主动查询同时触发，只允许推进一次
            if (!pipelineTask.markCompleted(nodeId)) {
                log.info("node already handled historyId={} nodeId={}", nodeRecord.getHistoryId(), nodeId);
                return;
            }
            if (processStatus.isFailStatus()) {
                pipelineTask.setTerminated(true);
                failFast = true;
            }
        }

        //2 节点执行完成是否触发整个流水线结束
        inFlightNodeRegistry.remove(nodeRecord.getHistoryId(), nodeId);
        decrementInFlight(nodeRecord.getHistoryId());
        NodeStatusChange statusChange = buildStatusChange(pipelineTask, nodeRecord.getHistoryId(),
                nodeId, processStatus);
        pipelineEndProcessor.statusChange(statusChange);

        if (failFast) {
            //默认fail-fast：停止其他运行中的节点并阻止后续节点下发
            stopRunningNodesOnFail(pipelineTask, nodeId);
            return;
        }

        //3 推进可执行的后继节点
        scheduleNext(pipelineTask);
    }

    /**
     * fail-fast 停止：清理调度上下文，运行中节点置为STOP并通知client停止轮询与构建进程
     */
    private void stopRunningNodesOnFail(PipelineTask pipelineTask, String failedNodeId) {
        String historyId = pipelineTask.getHistoryId();
        pipelineTask.setTerminated(true);
        pipelineTaskMap.remove(historyId, pipelineTask);
        inFlightByHistory.remove(historyId);
        inFlightNodeRegistry.removeByHistory(historyId);

        List<String> runningNodeIds = collectRunningNodeIds(historyId).stream()
                .filter(nodeId -> !Objects.equals(nodeId, failedNodeId))
                .collect(Collectors.toList());
        nodeRecordRepository.updateRunningNodeStatus(historyId, ProcessStatus.STOP);
        String logId = resolveLogId(pipelineTask, historyId);
        updateSubLogStatus(logId, failedNodeId, ProcessStatus.FAIL.getType());
        runningNodeIds.forEach(nodeId -> updateSubLogStatus(logId, nodeId, ProcessStatus.STOP.getType()));

        StopDispatch stopDispatch = new StopDispatch();
        stopDispatch.setLogType(LogType.PIPELINE);
        stopDispatch.setTargetId(historyId);
        clientInvoker.stopTaskLoopQuery(stopDispatch);
        log.info("pipeline fail fast stop running nodes historyId={} failedNodeId={} stoppedNodes={}",
                historyId, failedNodeId, runningNodeIds);
    }

    private boolean isPrNode(TaskNode taskNode) {
        return ExecuteType.PR_REVIEW.name().equals(taskNode.getExecuteType())
                || ExecuteType.PR_MERGE.name().equals(taskNode.getExecuteType());
    }

    /**
     * PR审核/PR合并节点由master直接调用console执行：
     * PR审核主动查询一次Git CR状态，PR合并校验CR后调用Git平台合并。
     * 等待CR/等待webhook期间保持RUNNING，后续由webhook或手动刷新经console同步推进。
     */
    private void executePrNode(PipelineTask pipelineTask, TaskNode taskNode) {
        NodeRecordBO record = ensurePrNodeRecord(taskNode);
        taskNode.setRecordId(record.getRecordId());
        PrNodeRequest request = new PrNodeRequest();
        request.setPrId(taskNode.getPrId());
        request.setServiceId(taskNode.getServiceId());
        request.setHistoryId(taskNode.getHistoryId());
        request.setNodeId(taskNode.getNodeId());
        request.setRecordId(record.getRecordId());
        request.setBranch(taskNode.getBranch());
        request.setOperator(resolveOperator(taskNode.getHistoryId()));

        PrNodeSyncResult result;
        try {
            if (ExecuteType.PR_MERGE.name().equals(taskNode.getExecuteType())) {
                result = consoleInvoker.mergePr(request);
            } else {
                result = consoleInvoker.syncPrReview(request);
            }
        } catch (Exception e) {
            log.error("invoke console pr node error historyId={} nodeId={}", taskNode.getHistoryId(),
                    taskNode.getNodeId(), e);
            result = null;
        }
        applyPrNodeResult(pipelineTask, taskNode, record, result);
    }

    private NodeRecordBO ensurePrNodeRecord(TaskNode taskNode) {
        List<NodeRecordBO> records = nodeRecordRepository.getRecordsByHistoryId(taskNode.getHistoryId());
        NodeRecordBO exist = Objects.isNull(records) ? null : records.stream()
                .filter(record -> Objects.equals(taskNode.getNodeId(), record.getNodeId()))
                .findFirst().orElse(null);
        if (Objects.nonNull(exist)) {
            if (ProcessStatus.isCompleteStatus(exist.getStatus())) {
                //恢复/重试场景下复用了历史记录，重新进入运行态
                nodeRecordRepository.updateNodeRecordStatus(exist.getRecordId(),
                        ProcessStatus.RUNNING.getType(), null);
                exist.setStatus(ProcessStatus.RUNNING.getType());
                exist.setResult(null);
            }
            return exist;
        }
        NodeRecordBO record = new NodeRecordBO();
        record.setRecordId(uniqueIdService.getUniqueId());
        record.setNodeId(taskNode.getNodeId());
        record.setHistoryId(taskNode.getHistoryId());
        record.setStatus(ProcessStatus.RUNNING.getType());
        record.setCreateTime(System.currentTimeMillis());
        record.setUpdateTime(System.currentTimeMillis());
        nodeRecordRepository.saveNodeRecord(record);
        log.info("create pr node record historyId={} nodeId={} recordId={}", taskNode.getHistoryId(),
                taskNode.getNodeId(), record.getRecordId());
        return record;
    }

    private void applyPrNodeResult(PipelineTask pipelineTask, TaskNode taskNode, NodeRecordBO record,
                                   PrNodeSyncResult result) {
        NodeRecordBO latest = nodeRecordRepository.getRecordById(record.getRecordId());
        if (Objects.nonNull(latest) && ProcessStatus.isCompleteStatus(latest.getStatus())) {
            log.info("pr node record already complete historyId={} nodeId={} status={}",
                    taskNode.getHistoryId(), taskNode.getNodeId(), latest.getStatus());
            return;
        }
        if (Objects.isNull(result)) {
            String message = ExecuteType.PR_MERGE.name().equals(taskNode.getExecuteType())
                    ? "PR合并失败：无法连接Windy服务" : "PR审核查询失败：无法连接Windy服务";
            finishPrNode(pipelineTask, taskNode, record, ProcessStatus.FAIL,
                    new ArrayList<>(Collections.singletonList(message)));
            return;
        }
        List<String> messages = resolvePrMessages(result, taskNode);
        if (result.isTerminateHistory()) {
            terminateByPrNode(pipelineTask, taskNode, record, messages);
            return;
        }
        Integer statusType = result.getStatus();
        if (Objects.isNull(statusType) || Objects.equals(statusType, ProcessStatus.RUNNING.getType())) {
            //保持RUNNING：等待CR审核、等待webhook同步或Git查询异常时写进度日志，不推进后续节点
            nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(),
                    ProcessStatus.RUNNING.getType(), messages);
            log.info("pr node keep running historyId={} nodeId={} message={}", taskNode.getHistoryId(),
                    taskNode.getNodeId(), messages);
            return;
        }
        ProcessStatus status = ProcessStatus.exchange(statusType);
        if (Objects.isNull(status)) {
            log.warn("pr node result status invalid historyId={} nodeId={} status={}",
                    taskNode.getHistoryId(), taskNode.getNodeId(), statusType);
            return;
        }
        finishPrNode(pipelineTask, taskNode, record, status, messages);
    }

    private List<String> resolvePrMessages(PrNodeSyncResult result, TaskNode taskNode) {
        if (Objects.nonNull(result.getMessageList()) && !result.getMessageList().isEmpty()) {
            return new ArrayList<>(result.getMessageList());
        }
        if (StringUtils.isNotBlank(result.getMessage())) {
            return new ArrayList<>(Collections.singletonList(result.getMessage()));
        }
        Integer status = result.getStatus();
        if (Objects.equals(status, ProcessStatus.SUCCESS.getType())) {
            String message = ExecuteType.PR_MERGE.name().equals(taskNode.getExecuteType())
                    ? "PR合并成功" : "PR审核通过";
            return new ArrayList<>(Collections.singletonList(message));
        }
        return new ArrayList<>(Collections.singletonList(PR_NODE_DEFAULT_WAITING_MSG));
    }

    private void finishPrNode(PipelineTask pipelineTask, TaskNode taskNode, NodeRecordBO record,
                              ProcessStatus status, List<String> messages) {
        NodeRecordBO latest = nodeRecordRepository.getRecordById(record.getRecordId());
        if (Objects.nonNull(latest) && ProcessStatus.isCompleteStatus(latest.getStatus())) {
            return;
        }
        nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(), status.getType(), messages);
        updateSubLogStatus(pipelineTask.getLogId(), taskNode.getNodeId(), status.getType());
        record.setStatus(status.getType());
        record.setResult(messages);
        statusChange(record);
    }

    /**
     * PR被关闭或被外部合并：PR节点记录写明Git操作人、动作与时间后终止整条流水线
     */
    private void terminateByPrNode(PipelineTask pipelineTask, TaskNode taskNode, NodeRecordBO record,
                                   List<String> messages) {
        Integer stopStatus = ProcessStatus.STOP.getType();
        //先将PR节点置为STOP并写入Git事件备注，stopEvent只会把RUNNING节点刷为STOP，不会覆盖该备注
        nodeRecordRepository.updateNodeRecordStatus(record.getRecordId(), stopStatus, messages);
        updateSubLogStatus(pipelineTask.getLogId(), taskNode.getNodeId(), stopStatus);
        InternalEvent event = new InternalEvent();
        event.setEventType(EventType.STOP);
        event.setLogType(LogType.PIPELINE);
        event.setTargetId(taskNode.getHistoryId());
        InternalEventFactory.sendNotifyEvent(event);
        log.info("pr node terminate pipeline historyId={} nodeId={} message={}",
                taskNode.getHistoryId(), taskNode.getNodeId(), messages);
    }

    private String resolveOperator(String historyId) {
        if (StringUtils.isBlank(historyId)) {
            return null;
        }
        try {
            PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
            return Objects.nonNull(history) ? history.getExecutor() : null;
        } catch (Exception e) {
            log.warn("resolve pipeline operator error historyId={}", historyId);
            return null;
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
        PipelineTask pipelineTask = pipelineTaskMap.remove(historyId);
        if (Objects.nonNull(pipelineTask)) {
            synchronized (pipelineTask) {
                pipelineTask.setTerminated(true);
            }
        }
        inFlightByHistory.remove(historyId);
        inFlightNodeRegistry.removeByHistory(historyId);

        List<String> runningNodeIds = collectRunningNodeIds(historyId);
        pipelineHistoryRepository.updateStatus(historyId, ProcessStatus.STOP);
        nodeRecordRepository.updateRunningNodeStatus(historyId, ProcessStatus.STOP);
        String logId = resolveLogId(pipelineTask, historyId);
        runningNodeIds.forEach(nodeId -> updateSubLogStatus(logId, nodeId, ProcessStatus.STOP.getType()));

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
        return pipelineTaskMap.values().stream().mapToInt(PipelineTask::remainingCount).sum();
    }

    /**
     * 当前已下发、等待回调的在途节点总数
     */
    public Integer getRunningNodeCount() {
        return inFlightByHistory.values().stream().mapToInt(AtomicInteger::get).sum();
    }

    private List<String> collectRunningNodeIds(String historyId) {
        try {
            List<NodeRecordBO> records = nodeRecordRepository.getRecordsByHistoryId(historyId);
            if (Objects.isNull(records)) {
                return Collections.emptyList();
            }
            return records.stream()
                    .filter(record -> Objects.equals(record.getStatus(), ProcessStatus.RUNNING.getType()))
                    .map(NodeRecordBO::getNodeId)
                    .filter(StringUtils::isNotBlank)
                    .collect(Collectors.toList());
        } catch (Exception e) {
            log.warn("collect running node ids error historyId={}", historyId);
            return Collections.emptyList();
        }
    }

    private String resolveLogId(PipelineTask pipelineTask, String historyId) {
        if (Objects.nonNull(pipelineTask) && StringUtils.isNotBlank(pipelineTask.getLogId())) {
            return pipelineTask.getLogId();
        }
        if (Objects.isNull(dispatchLogRepository)) {
            return null;
        }
        try {
            DispatchLogBO dispatchLog = dispatchLogRepository.getDispatchLogBySourceRecordId(historyId);
            return Objects.nonNull(dispatchLog) ? dispatchLog.getLogId() : null;
        } catch (Exception e) {
            log.warn("resolve dispatch log error historyId={}", historyId);
            return null;
        }
    }

    private void updateSubLogStatus(String logId, String nodeId, Integer status) {
        if (StringUtils.isBlank(logId) || StringUtils.isBlank(nodeId) || Objects.isNull(status)
                || Objects.isNull(subDispatchLogRepository)) {
            return;
        }
        try {
            subDispatchLogRepository.updateLogStatus(logId, nodeId, status);
        } catch (Exception e) {
            log.warn("update sub log status error logId={} nodeId={} status={}", logId, nodeId, status);
        }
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
