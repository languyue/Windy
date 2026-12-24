package com.zj.master.dispatch.pipeline.recovery;

import com.zj.common.enums.DispatchType;
import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.TraceUtils;
import com.zj.contract.model.pipeline.node.ApprovalContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.support.NodeContextKeys;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.master.dispatch.MasterAddressResolver;
import com.zj.master.dispatch.pipeline.PipelineExecuteProxy;
import com.zj.master.dispatch.pipeline.recorder.EnvironmentDeployRecorder;
import com.zj.master.dispatch.pipeline.recorder.PipelineArtifactRecorder;
import com.zj.master.dispatch.pipeline.recorder.PipelineDeploymentRecorder;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Client 失联确认后的分级恢复处置。
 *
 * <p>APPROVAL：自动重发到新 client 继续等待审批结果，超时预算沿用原始 executeTime 不延长；
 * HTTP/TEST：若 master 已落库续查上下文，重建 TaskNode 只恢复轮询不重复触发；
 * WAIT 及其它有副作用的节点：不自动重发，直接置 FAIL 交由人工确认远端结果后重试。</p>
 */
@Slf4j
@Component
public class ClientLostRecoveryService implements IClientLostRecoveryHandler {

    public static final String CLIENT_LOST_FAIL_MESSAGE = "执行节点失联，请确认远端结果后重试";

    private final InFlightNodeRegistry inFlightNodeRegistry;
    private final ClientInstanceDirectory clientInstanceDirectory;
    private final MasterAddressResolver masterAddressResolver;
    private final IClientInvoker clientInvoker;
    private final INodeRecordCommandRepository nodeRecordRepository;
    private final ISubDispatchLogCommandRepository subDispatchLogRepository;
    private final PipelineArtifactRecorder artifactRecorder;
    private final PipelineDeploymentRecorder deploymentRecorder;
    private final EnvironmentDeployRecorder environmentDeployRecorder;
    private final PipelineExecuteProxy pipelineExecuteProxy;
    private final UniqueIdService uniqueIdService;
    private final long defaultTimeoutMs;
    private final AtomicLong recoveryCount = new AtomicLong();

    public ClientLostRecoveryService(InFlightNodeRegistry inFlightNodeRegistry,
                                     ClientInstanceDirectory clientInstanceDirectory,
                                     MasterAddressResolver masterAddressResolver,
                                     IClientInvoker clientInvoker,
                                     INodeRecordCommandRepository nodeRecordRepository,
                                     ISubDispatchLogCommandRepository subDispatchLogRepository,
                                     PipelineArtifactRecorder artifactRecorder,
                                     PipelineDeploymentRecorder deploymentRecorder,
                                     EnvironmentDeployRecorder environmentDeployRecorder,
                                     PipelineExecuteProxy pipelineExecuteProxy,
                                     UniqueIdService uniqueIdService,
                                     @Value("${windy.client-lost.node-timeout-ms:7200000}") long defaultTimeoutMs) {
        this.inFlightNodeRegistry = inFlightNodeRegistry;
        this.clientInstanceDirectory = clientInstanceDirectory;
        this.masterAddressResolver = masterAddressResolver;
        this.clientInvoker = clientInvoker;
        this.nodeRecordRepository = nodeRecordRepository;
        this.subDispatchLogRepository = subDispatchLogRepository;
        this.artifactRecorder = artifactRecorder;
        this.deploymentRecorder = deploymentRecorder;
        this.environmentDeployRecorder = environmentDeployRecorder;
        this.pipelineExecuteProxy = pipelineExecuteProxy;
        this.uniqueIdService = uniqueIdService;
        this.defaultTimeoutMs = defaultTimeoutMs;
    }

    public long getRecoveryCount() {
        return recoveryCount.get();
    }

    @Override
    public boolean isTimedOut(InFlightNode node, long now) {
        if (Objects.isNull(node) || Objects.isNull(node.getTaskNode())) {
            return false;
        }
        TaskNode taskNode = node.getTaskNode();
        long start = Objects.nonNull(taskNode.getExecuteTime()) && taskNode.getExecuteTime() > 0
                ? taskNode.getExecuteTime() : node.getDispatchTime();
        long timeout = resolveTimeout(taskNode);
        return timeout > 0 && now - start >= timeout;
    }

    @Override
    public void handleTimeout(InFlightNode node) {
        log.warn("client lost recovery timeout, finalize as TIMEOUT historyId={} nodeId={} recordId={} executeType={}",
                node.getHistoryId(), node.getNodeId(), node.getRecordId(), node.getExecuteType());
        finalizeNode(node, ProcessStatus.TIMEOUT, new ArrayList<>(
                Collections.singletonList(ProcessStatus.TIMEOUT.getDesc())));
    }

    @Override
    public void handleExpired(InFlightNode node) {
        if (isTimedOut(node, System.currentTimeMillis())) {
            handleTimeout(node);
            return;
        }
        String executeType = node.getExecuteType();
        if (ExecuteType.APPROVAL.name().equals(executeType)) {
            handleApprovalExpired(node);
            return;
        }
        if (ExecuteType.TEST.name().equals(executeType) || ExecuteType.HTTP.name().equals(executeType)) {
            if (tryQueryOnlyRecovery(node)) {
                return;
            }
        }
        // WAIT 及有副作用的节点类型：一期不跨 client 重发，直接失败交人工确认后重试
        log.warn("client lost recovery expired, mark node FAIL historyId={} nodeId={} executeType={} recordId={}",
                node.getHistoryId(), node.getNodeId(), executeType, node.getRecordId());
        finalizeNode(node, ProcessStatus.FAIL, new ArrayList<>(
                Collections.singletonList(CLIENT_LOST_FAIL_MESSAGE)));
    }

    /**
     * APPROVAL：窗口内审批可能已经完成，未完成则自动重发到新 client 继续轮询
     */
    private void handleApprovalExpired(InFlightNode node) {
        NodeRecordBO existing = resolveRecord(node);
        if (Objects.nonNull(existing) && ProcessStatus.isCompleteStatus(existing.getStatus())) {
            log.info("approval node already complete in recovery window, advance pipeline historyId={} nodeId={} recordId={} status={}",
                    node.getHistoryId(), node.getNodeId(), existing.getRecordId(), existing.getStatus());
            inFlightNodeRegistry.remove(node.getHistoryId(), node.getNodeId());
            pipelineExecuteProxy.statusChange(existing);
            return;
        }
        ClientInstance target = clientInstanceDirectory.selectOne();
        if (Objects.isNull(target)) {
            log.warn("no available client for approval redispatch, mark FAIL historyId={} nodeId={}",
                    node.getHistoryId(), node.getNodeId());
            finalizeNode(node, ProcessStatus.FAIL, new ArrayList<>(
                    Collections.singletonList(CLIENT_LOST_FAIL_MESSAGE)));
            return;
        }
        String oldRecordId = Objects.nonNull(existing) ? existing.getRecordId() : node.getRecordId();
        String newRecordId = uniqueIdService.getUniqueId();
        if (!prepareNodeRecordForRedispatch(node, existing, newRecordId)) {
            log.warn("prepare approval node record failed, mark FAIL historyId={} nodeId={} newRecordId={}",
                    node.getHistoryId(), node.getNodeId(), newRecordId);
            finalizeNode(node, ProcessStatus.FAIL, new ArrayList<>(
                    Collections.singletonList(CLIENT_LOST_FAIL_MESSAGE)));
            return;
        }
        node.prepareRedispatch(newRecordId, target.getIp(), target.getAddress(), false);
        TaskNode taskNode = node.getTaskNode();
        taskNode.setRecordId(newRecordId);
        taskNode.setLogId(node.getLogId());
        taskNode.setDispatchType(DispatchType.PIPELINE.name());
        taskNode.setMasterIp(masterAddressResolver.resolve());
        taskNode.setQueryOnly(null);
        applyTraceId(taskNode);
        updateSubLogStatus(node.getLogId(), node.getNodeId(), ProcessStatus.RUNNING.getType());
        boolean dispatched;
        try {
            dispatched = clientInvoker.runPipelineTaskToInstance(taskNode, target.getAddress());
        } catch (RuntimeException e) {
            log.warn("redispatch approval node error historyId={} nodeId={}", node.getHistoryId(),
                    node.getNodeId(), e);
            dispatched = false;
        }
        if (!dispatched) {
            log.warn("redispatch approval node fail historyId={} nodeId={} newRecordId={} client={}",
                    node.getHistoryId(), node.getNodeId(), newRecordId, target.getAddress());
            finalizeNode(node, ProcessStatus.FAIL, new ArrayList<>(
                    Collections.singletonList(CLIENT_LOST_FAIL_MESSAGE)));
            return;
        }
        recoveryCount.incrementAndGet();
        log.warn("approval node redispatched after client lost historyId={} nodeId={} oldRecordId={} newRecordId={} client={}",
                node.getHistoryId(), node.getNodeId(), oldRecordId, newRecordId, target.getAddress());
    }

    /**
     * 适用类型按续查上下文重建 TaskNode，仅恢复状态查询不重复触发
     */
    private boolean tryQueryOnlyRecovery(InFlightNode node) {
        NodeRecordBO record = resolveRecord(node);
        if (Objects.nonNull(record) && ProcessStatus.isCompleteStatus(record.getStatus())) {
            inFlightNodeRegistry.remove(node.getHistoryId(), node.getNodeId());
            pipelineExecuteProxy.statusChange(record);
            return true;
        }
        if (Objects.isNull(record) || StringUtils.isBlank(record.getRecordId())) {
            return false;
        }
        String recordId = record.getRecordId();
        Map<String, Object> resumeContext = resolveResumeContext(record);
        if (Objects.isNull(resumeContext)) {
            log.info("node record has no resume context, skip query-only recovery historyId={} nodeId={} recordId={}",
                    node.getHistoryId(), node.getNodeId(), recordId);
            return false;
        }
        TaskNode taskNode = node.getTaskNode();
        RefreshContext refreshContext = taskNode.getRefreshContext();
        String resumeType = asString(resumeContext.get(NodeContextKeys.TYPE));
        if (NodeContextKeys.TYPE_HTTP.equals(resumeType)) {
            if (Objects.isNull(refreshContext) || StringUtils.isBlank(refreshContext.getUrl())) {
                log.info("http node has no query url, skip query-only recovery historyId={} nodeId={} recordId={}",
                        node.getHistoryId(), node.getNodeId(), recordId);
                return false;
            }
            Map<String, Object> triggerContext = asMap(resumeContext.get(NodeContextKeys.TRIGGER_CONTEXT));
            if (Objects.nonNull(triggerContext)) {
                refreshContext.setTriggerContext(triggerContext);
            }
        } else if (NodeContextKeys.TYPE_TEST.equals(resumeType)) {
            String refreshRecordId = asString(resumeContext.get(NodeContextKeys.REFRESH_RECORD_ID));
            if (StringUtils.isBlank(refreshRecordId) || Objects.isNull(refreshContext)) {
                log.info("test node has no refresh record id, skip query-only recovery historyId={} nodeId={} recordId={}",
                        node.getHistoryId(), node.getNodeId(), recordId);
                return false;
            }
            refreshContext.setRecordId(refreshRecordId);
        } else {
            return false;
        }
        ClientInstance target = clientInstanceDirectory.selectOne();
        if (Objects.isNull(target)) {
            log.warn("no available client for query-only recovery historyId={} nodeId={}",
                    node.getHistoryId(), node.getNodeId());
            return false;
        }
        node.prepareRedispatch(recordId, target.getIp(), target.getAddress(), true);
        if (!Objects.equals(ProcessStatus.RUNNING.getType(), record.getStatus())) {
            nodeRecordRepository.updateNodeRecordStatus(recordId, ProcessStatus.RUNNING.getType(), null);
        }
        taskNode.setRecordId(recordId);
        taskNode.setLogId(node.getLogId());
        taskNode.setDispatchType(DispatchType.PIPELINE.name());
        taskNode.setMasterIp(masterAddressResolver.resolve());
        taskNode.setQueryOnly(true);
        applyTraceId(taskNode);
        boolean dispatched;
        try {
            dispatched = clientInvoker.runPipelineTaskToInstance(taskNode, target.getAddress());
        } catch (RuntimeException e) {
            log.warn("query-only recovery dispatch error historyId={} nodeId={}", node.getHistoryId(),
                    node.getNodeId(), e);
            dispatched = false;
        }
        if (!dispatched) {
            log.warn("query-only recovery dispatch fail historyId={} nodeId={} recordId={} type={} client={}",
                    node.getHistoryId(), node.getNodeId(), recordId, resumeType, target.getAddress());
            return false;
        }
        recoveryCount.incrementAndGet();
        log.warn("query-only recovery redispatched, resume polling only historyId={} nodeId={} recordId={} type={} client={}",
                node.getHistoryId(), node.getNodeId(), recordId, resumeType, target.getAddress());
        return true;
    }

    /**
     * 重发前准备 node_record：复用 (history_id, node_id) 唯一行切换 recordId，避免插入冲突
     */
    private boolean prepareNodeRecordForRedispatch(InFlightNode node, NodeRecordBO existing,
                                                   String newRecordId) {
        if (Objects.nonNull(existing)) {
            boolean reset = nodeRecordRepository.resetNodeRecord(node.getHistoryId(), node.getNodeId(),
                    newRecordId, ProcessStatus.RUNNING.getType());
            if (reset) {
                return true;
            }
            NodeRecordBO latest = nodeRecordRepository.getRecordById(newRecordId);
            return Objects.nonNull(latest);
        }
        NodeRecordBO record = new NodeRecordBO();
        record.setRecordId(newRecordId);
        record.setNodeId(node.getNodeId());
        record.setHistoryId(node.getHistoryId());
        record.setStatus(ProcessStatus.RUNNING.getType());
        record.setCreateTime(System.currentTimeMillis());
        record.setUpdateTime(System.currentTimeMillis());
        try {
            return nodeRecordRepository.saveNodeRecord(record);
        } catch (RuntimeException e) {
            //并发通知抢先建行时唯一键冲突，新 recordId 已存在说明已被另一路处理
            NodeRecordBO latest = nodeRecordRepository.getRecordById(newRecordId);
            return Objects.nonNull(latest);
        }
    }

    /**
     * 收尾置终态并推进流水线。已有终态时不覆盖，只做幂等推进
     */
    private void finalizeNode(InFlightNode node, ProcessStatus status, List<String> messages) {
        try {
            NodeRecordBO existing = resolveRecord(node);
            if (Objects.nonNull(existing) && ProcessStatus.isCompleteStatus(existing.getStatus())) {
                log.info("node record already complete, skip finalize historyId={} nodeId={} status={}",
                        node.getHistoryId(), node.getNodeId(), existing.getStatus());
                inFlightNodeRegistry.remove(node.getHistoryId(), node.getNodeId());
                pipelineExecuteProxy.statusChange(existing);
                return;
            }
            String recordId = Objects.nonNull(existing) && StringUtils.isNotBlank(existing.getRecordId())
                    ? existing.getRecordId()
                    : StringUtils.defaultIfBlank(node.getRecordId(), uniqueIdService.getUniqueId());
            NodeRecordBO record = new NodeRecordBO();
            record.setRecordId(recordId);
            record.setNodeId(node.getNodeId());
            record.setHistoryId(node.getHistoryId());
            record.setStatus(status.getType());
            record.setResult(messages);
            record.setCreateTime(Objects.nonNull(existing) && Objects.nonNull(existing.getCreateTime())
                    ? existing.getCreateTime() : System.currentTimeMillis());
            record.setUpdateTime(System.currentTimeMillis());
            if (Objects.nonNull(existing)) {
                nodeRecordRepository.resetNodeRecord(node.getHistoryId(), node.getNodeId(), recordId,
                        status.getType());
                nodeRecordRepository.updateNodeRecordStatus(recordId, status.getType(), messages);
            } else {
                try {
                    nodeRecordRepository.saveNodeRecord(record);
                } catch (RuntimeException e) {
                    log.warn("save node record conflict when finalize, update by recordId historyId={} nodeId={}",
                            node.getHistoryId(), node.getNodeId());
                    nodeRecordRepository.updateNodeRecordStatus(recordId, status.getType(), messages);
                }
            }
            updateSubLogStatus(node.getLogId(), node.getNodeId(), status.getType());
            artifactRecorder.record(record);
            deploymentRecorder.record(record);
            environmentDeployRecorder.record(record);
            inFlightNodeRegistry.remove(node.getHistoryId(), node.getNodeId());
            pipelineExecuteProxy.statusChange(record);
            log.warn("client lost recovery finalized node historyId={} nodeId={} recordId={} status={} message={}",
                    node.getHistoryId(), node.getNodeId(), recordId, status, messages);
        } catch (Exception e) {
            log.error("finalize node after client lost error historyId={} nodeId={} status={}",
                    node.getHistoryId(), node.getNodeId(), status, e);
        }
    }

    private NodeRecordBO resolveRecord(InFlightNode node) {
        NodeRecordBO record = null;
        if (StringUtils.isNotBlank(node.getRecordId())) {
            record = nodeRecordRepository.getRecordById(node.getRecordId());
        }
        if (Objects.isNull(record)) {
            record = nodeRecordRepository.getRecordsByNodeIdAndHistory(node.getHistoryId(),
                    node.getNodeId());
        }
        return record;
    }

    private long resolveTimeout(TaskNode taskNode) {
        RefreshContext refreshContext = taskNode.getRefreshContext();
        if (Objects.nonNull(refreshContext) && Objects.nonNull(refreshContext.getPollTimeoutMs())
                && refreshContext.getPollTimeoutMs() > 0) {
            return refreshContext.getPollTimeoutMs();
        }
        if (Objects.nonNull(taskNode.getExpireTime()) && taskNode.getExpireTime() > 0) {
            return taskNode.getExpireTime();
        }
        if (taskNode.getRequestContext() instanceof ApprovalContext) {
            Integer maxWait = ((ApprovalContext) taskNode.getRequestContext()).getMaxWait();
            if (Objects.nonNull(maxWait) && maxWait > 0) {
                return maxWait * 1000L;
            }
        }
        return defaultTimeoutMs;
    }

    private Map<String, Object> resolveResumeContext(NodeRecordBO record) {
        if (Objects.isNull(record) || Objects.isNull(record.getPipelineContext())) {
            return null;
        }
        return asMap(record.getPipelineContext().get(NodeContextKeys.RESUME_CONTEXT));
    }

    private Map<String, Object> asMap(Object value) {
        if (!(value instanceof Map)) {
            return null;
        }
        Map<?, ?> source = (Map<?, ?>) value;
        Map<String, Object> result = new LinkedHashMap<>();
        source.forEach((key, item) -> {
            if (Objects.nonNull(key)) {
                result.put(String.valueOf(key), item);
            }
        });
        return result;
    }

    private String asString(Object value) {
        if (Objects.isNull(value)) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return StringUtils.isBlank(text) ? null : text;
    }

    private void applyTraceId(TaskNode taskNode) {
        String traceId = TraceUtils.getTraceId();
        if (StringUtils.isBlank(traceId)) {
            TraceUtils.initTrace();
            traceId = TraceUtils.getTraceId();
        }
        taskNode.setTraceId(traceId);
    }

    private void updateSubLogStatus(String logId, String nodeId, Integer status) {
        if (StringUtils.isBlank(logId) || StringUtils.isBlank(nodeId) || Objects.isNull(status)) {
            return;
        }
        try {
            subDispatchLogRepository.updateLogStatus(logId, nodeId, status);
        } catch (Exception e) {
            log.warn("update sub log status error logId={} nodeId={} status={}", logId, nodeId, status);
        }
    }
}
