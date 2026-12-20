package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 系统审计日志事件。
 *
 * @author guyuelan
 */
@Data
public class AuditLogBO {

    /**
     * 事件唯一标识
     */
    private String eventId;

    /**
     * 链路追踪ID
     */
    private String traceId;

    /**
     * 事件类别 AUTH/ADMIN/AUTHORIZATION/SYSTEM
     */
    private String category;

    /**
     * 事件动作
     */
    private String action;

    /**
     * 结果 SUCCESS/FAILURE/DENIED
     */
    private String outcome;

    /**
     * 风险级别 LOW/MEDIUM/HIGH
     */
    private String riskLevel;

    /**
     * 操作人ID
     */
    private String actorId;

    /**
     * 操作人名称
     */
    private String actorName;

    /**
     * 操作人类型 USER/API_TOKEN/ANONYMOUS/SYSTEM
     */
    private String actorType;

    /**
     * 客户端IP
     */
    private String clientIp;

    /**
     * 客户端User-Agent
     */
    private String userAgent;

    /**
     * HTTP方法
     */
    private String requestMethod;

    /**
     * 请求URI
     */
    private String requestUri;

    /**
     * 操作对象类型
     */
    private String targetType;

    /**
     * 操作对象ID
     */
    private String targetId;

    /**
     * 操作对象名称
     */
    private String targetName;

    /**
     * 错误码
     */
    private String errorCode;

    /**
     * 错误信息
     */
    private String errorMessage;

    /**
     * 事件详情（脱敏JSON）
     */
    private String detail;

    /**
     * 耗时毫秒
     */
    private Long durationMs;

    /**
     * 创建时间戳（毫秒）
     */
    private Long createTime;
}
