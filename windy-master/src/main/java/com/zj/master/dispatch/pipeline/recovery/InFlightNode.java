package com.zj.master.dispatch.pipeline.recovery;

import com.zj.contract.model.pipeline.node.TaskNode;
import lombok.Getter;
import lombok.Setter;

/**
 * master 内存中的在途节点：已派发、等待终态通知的流水线节点。
 *
 * <p>只存在于当前 master 进程内存，不做任何持久化；失联检测只扫描这批节点。</p>
 */
@Getter
public class InFlightNode {

    public enum LostState {
        /**
         * 正常在途
         */
        NONE,
        /**
         * 已判定失联，处于恢复窗口内，保持 RUNNING 不重发
         */
        LOST_WAITING,
        /**
         * 恢复处置已启动或已重发，等待结果或超时收尾
         */
        RECOVERING
    }

    private final String historyId;
    private final String nodeId;
    private final String logId;
    private final String executeType;
    private final TaskNode taskNode;
    private final long dispatchTime;

    /**
     * 实际派发到的 client IP，失联判定用
     */
    @Setter
    private volatile String clientIp;

    /**
     * 实际派发到的 client 地址（host:port），探活与重发直连用
     */
    @Setter
    private volatile String clientAddress;

    /**
     * 当前 epoch 的记录Id
     */
    @Setter
    private volatile String recordId;

    /**
     * 是否为只恢复轮询（queryOnly）的重发
     */
    @Setter
    private volatile boolean queryOnly;

    private volatile LostState state = LostState.NONE;
    private volatile long recoveryDeadline;
    private volatile boolean recoveryAttempted;
    private volatile boolean timeoutClaimed;

    public InFlightNode(TaskNode taskNode, String clientIp, String clientAddress, String recordId,
                        long dispatchTime) {
        this.taskNode = taskNode;
        this.historyId = taskNode.getHistoryId();
        this.nodeId = taskNode.getNodeId();
        this.logId = taskNode.getLogId();
        this.executeType = taskNode.getExecuteType();
        this.clientIp = clientIp;
        this.clientAddress = clientAddress;
        this.recordId = recordId;
        this.dispatchTime = dispatchTime;
    }

    public String key() {
        return keyOf(historyId, nodeId);
    }

    public static String keyOf(String historyId, String nodeId) {
        return historyId + "#" + nodeId;
    }

    /**
     * 标记失联进入恢复窗口，只有正常在途的节点才能第一次进入
     */
    public synchronized boolean markLost(long deadline) {
        if (state != LostState.NONE) {
            return false;
        }
        state = LostState.LOST_WAITING;
        recoveryDeadline = deadline;
        return true;
    }

    /**
     * 抢占恢复窗口到期的处置权，保证每个节点只处置一次
     */
    public synchronized boolean claimRecovery() {
        if (state != LostState.LOST_WAITING || recoveryAttempted) {
            return false;
        }
        state = LostState.RECOVERING;
        recoveryAttempted = true;
        recoveryDeadline = 0;
        return true;
    }

    /**
     * 抢占超时收尾的处置权，窗口内与重发等待期都各自只允许收尾一次
     */
    public synchronized boolean claimTimeout() {
        if (state == LostState.NONE || timeoutClaimed) {
            return false;
        }
        timeoutClaimed = true;
        recoveryAttempted = true;
        state = LostState.RECOVERING;
        recoveryDeadline = 0;
        return true;
    }

    /**
     * 切换 epoch：更新记录Id与新的落点，进入重发等待期
     */
    public synchronized void prepareRedispatch(String newRecordId, String targetIp, String targetAddress,
                                               boolean queryOnly) {
        this.recordId = newRecordId;
        this.clientIp = targetIp;
        this.clientAddress = targetAddress;
        this.queryOnly = queryOnly;
        this.state = LostState.RECOVERING;
        this.recoveryAttempted = true;
        this.recoveryDeadline = 0;
    }

    /**
     * 绑定首次 CREATE 通知带来的记录Id，已有 epoch 时不覆盖
     */
    synchronized boolean bindRecordId(String recordId) {
        if (org.apache.commons.lang.StringUtils.isBlank(this.recordId)) {
            this.recordId = recordId;
            return true;
        }
        return false;
    }
}
