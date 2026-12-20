package com.zj.contract.interaction.audit;

import lombok.Data;

/**
 * 审计日志展示视图。
 *
 * @author guyuelan
 */
@Data
public class AuditLogView {

  private String eventId;

  private String traceId;

  private String category;

  private String action;

  private String outcome;

  private String riskLevel;

  private String actorId;

  private String actorName;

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

  private String detail;

  private Long durationMs;

  private Long createTime;
}
