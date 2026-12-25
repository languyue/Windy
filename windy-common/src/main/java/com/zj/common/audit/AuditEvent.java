package com.zj.common.audit;

import lombok.Data;
import lombok.experimental.Accessors;

/**
 * 审计事件载体，业务代码只需填写事件本身的语义字段，
 * 操作人、客户端IP、请求URI 等上下文由审计写入服务自动补齐。
 *
 * @author guyuelan
 */
@Data
@Accessors(chain = true)
public class AuditEvent {

    private AuditCategory category;

    private String action;

    private AuditOutcome outcome;

    private AuditRiskLevel riskLevel;

    private String actorId;

    private String actorName;

    /**
     * USER / API_TOKEN / ANONYMOUS / SYSTEM
     */
    private String actorType;

    private String clientIp;

    private String userAgent;

    private String requestMethod;

    private String requestUri;

    private String targetType;

    private String targetId;

    private String targetName;

    private String errorCode;

    private String errorMessage;

    /**
     * 已脱敏的事件详情JSON
     */
    private String detail;

    private Long durationMs;

    private String traceId;
}
