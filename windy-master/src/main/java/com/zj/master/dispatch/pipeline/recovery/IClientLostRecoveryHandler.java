package com.zj.master.dispatch.pipeline.recovery;

/**
 * 失联确认后的恢复处置入口，由扫描线程调用。
 */
public interface IClientLostRecoveryHandler {

    /**
     * 节点是否已超时（恢复窗口与重发等待期都按超时收尾）
     */
    boolean isTimedOut(InFlightNode node, long now);

    /**
     * 超时收尾：按 TIMEOUT 置终态并推进流水线
     */
    void handleTimeout(InFlightNode node);

    /**
     * 恢复窗口到期：按节点类型分级恢复
     */
    void handleExpired(InFlightNode node);
}
