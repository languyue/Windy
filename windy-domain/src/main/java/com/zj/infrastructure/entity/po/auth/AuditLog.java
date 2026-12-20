package com.zj.infrastructure.entity.po.auth;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("audit_log")
public class AuditLog {

    private Long id;

    /**
     * 事件唯一标识
     */
    private String eventId;

    /**
     * 链路追踪ID
     */
    private String traceId;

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
     * 操作人ID
     */
    private String actorId;

    /**
     * 操作人名称
     */
    private String actorName;

    /**
     * 操作人类型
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
     * 事件详情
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
