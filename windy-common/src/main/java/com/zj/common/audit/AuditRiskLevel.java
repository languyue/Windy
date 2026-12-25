package com.zj.common.audit;

/**
 * 审计事件风险级别。
 *
 * @author guyuelan
 */
public enum AuditRiskLevel {

    /**
     * 低风险，常规查询与管理操作
     */
    LOW,

    /**
     * 中风险，权限变更、密码变更等
     */
    MEDIUM,

    /**
     * 高风险，批量删除、发布回滚、系统配置变更等
     */
    HIGH
}
