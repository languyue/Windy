package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 审计日志查询条件。
 *
 * @author guyuelan
 */
@Data
public class AuditLogQueryBO {

    /**
     * 事件类别
     */
    private String category;

    /**
     * 事件动作
     */
    private String action;

    /**
     * 结果
     */
    private String outcome;

    /**
     * 风险级别
     */
    private String riskLevel;

    /**
     * 操作人（按操作人ID精确匹配或名称模糊匹配）
     */
    private String actor;

    /**
     * 关键词（操作人、对象、URI、详情模糊匹配）
     */
    private String keyword;

    /**
     * 客户端IP（模糊匹配）
     */
    private String clientIp;

    /**
     * 开始时间（毫秒，包含）
     */
    private Long startTime;

    /**
     * 结束时间（毫秒，包含）
     */
    private Long endTime;
}
