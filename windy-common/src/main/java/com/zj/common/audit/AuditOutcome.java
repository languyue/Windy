package com.zj.common.audit;

/**
 * 审计事件结果。
 *
 * @author guyuelan
 */
public enum AuditOutcome {

    /**
     * 操作成功
     */
    SUCCESS,

    /**
     * 操作失败
     */
    FAILURE,

    /**
     * 被拒绝访问
     */
    DENIED
}
