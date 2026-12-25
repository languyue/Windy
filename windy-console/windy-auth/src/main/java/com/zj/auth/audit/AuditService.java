package com.zj.auth.audit;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fasterxml.jackson.databind.node.TextNode;
import com.zj.auth.entity.UserSession;
import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.repository.auth.IAuditLogCommandRepository;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.slf4j.MDC;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * 系统审计写入服务。
 *
 * <p>负责补齐操作人、客户端IP、请求URI 等上下文，对详情做递归脱敏与截断，
 * 写入失败只记录告警日志，绝不影响主业务流程。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class AuditService {

    private static final String MASK = "******";

    private static final int MAX_DETAIL_LENGTH = 4000;

    private static final String TRACE_ID_HEADER = "X-Trace-Id";

    private static final String ACTOR_USER = "USER";

    private static final String ACTOR_API_TOKEN = "API_TOKEN";

    private static final String ACTOR_ANONYMOUS = "ANONYMOUS";

    private final IAuditLogCommandRepository auditLogRepository;

    private final ObjectMapper objectMapper;

    private final AuditProperties auditProperties;

    public AuditService(IAuditLogCommandRepository auditLogRepository, ObjectMapper objectMapper,
        AuditProperties auditProperties) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
        this.auditProperties = auditProperties;
    }

    /**
     * 写出一条审计日志，任何异常都被吞掉并记录告警，避免拖垮业务请求
     */
    public void record(AuditEvent event) {
        if (Objects.isNull(event) || !auditProperties.isEnabled()) {
            return;
        }
        try {
            auditLogRepository.createAuditLog(toBO(event));
        } catch (Exception e) {
            log.warn("write audit log failed, action={}", event.getAction(), e);
        }
    }

    /**
     * 将对象序列化为脱敏后的JSON，供事件详情使用
     */
    public String serializeDetail(Object value) {
        if (Objects.isNull(value)) {
            return null;
        }
        try {
            JsonNode node = objectMapper.valueToTree(value);
            maskNode(node);
            return ClientRequestInfo.truncate(objectMapper.writeValueAsString(node), MAX_DETAIL_LENGTH);
        } catch (Exception e) {
            log.warn("serialize audit detail failed: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 当前安全上下文中的用户会话，匿名请求或无 SecurityContext 时返回 null
     */
    public static UserSession currentUserSession() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (Objects.isNull(authentication)
            || !(authentication.getPrincipal() instanceof UserSession)) {
            return null;
        }
        return (UserSession) authentication.getPrincipal();
    }

    private AuditLogBO toBO(AuditEvent event) {
        AuditLogBO bo = new AuditLogBO();
        bo.setEventId(UUID.randomUUID().toString().replace("-", ""));
        bo.setCategory(event.getCategory() == null ? AuditCategory.SYSTEM.name()
            : event.getCategory().name());
        bo.setAction(ClientRequestInfo.truncate(
            StringUtils.isBlank(event.getAction()) ? "unknown" : event.getAction(), 64));
        bo.setOutcome(event.getOutcome() == null ? AuditOutcome.SUCCESS.name()
            : event.getOutcome().name());
        bo.setRiskLevel(event.getRiskLevel() == null ? AuditRiskLevel.LOW.name()
            : event.getRiskLevel().name());

        fillActor(event);
        fillRequestContext(event);

        bo.setTraceId(ClientRequestInfo.truncate(resolveTraceId(event), 64));
        bo.setActorId(ClientRequestInfo.truncate(event.getActorId(), 64));
        bo.setActorName(ClientRequestInfo.truncate(event.getActorName(), 255));
        bo.setActorType(event.getActorType());
        bo.setClientIp(ClientRequestInfo.truncate(event.getClientIp(), 64));
        bo.setUserAgent(ClientRequestInfo.truncate(event.getUserAgent(), 512));
        bo.setRequestMethod(ClientRequestInfo.truncate(event.getRequestMethod(), 16));
        bo.setRequestUri(ClientRequestInfo.truncate(event.getRequestUri(), 512));
        bo.setTargetType(ClientRequestInfo.truncate(event.getTargetType(), 64));
        bo.setTargetId(ClientRequestInfo.truncate(event.getTargetId(), 128));
        bo.setTargetName(ClientRequestInfo.truncate(event.getTargetName(), 255));
        bo.setErrorCode(ClientRequestInfo.truncate(event.getErrorCode(), 64));
        bo.setErrorMessage(ClientRequestInfo.truncate(event.getErrorMessage(), 1024));
        bo.setDetail(resolveDetail(event));
        bo.setDurationMs(event.getDurationMs());
        bo.setCreateTime(System.currentTimeMillis());
        return bo;
    }

    private void fillActor(AuditEvent event) {
        if (StringUtils.isBlank(event.getActorId())) {
            UserSession session = currentUserSession();
            if (Objects.nonNull(session)) {
                event.setActorId(session.getUserId());
                event.setActorName(session.getUsername());
                event.setActorType(Objects.equals(TokenType.API_TOKEN, session.getTokenType())
                    ? ACTOR_API_TOKEN : ACTOR_USER);
            }
        }
        if (StringUtils.isBlank(event.getActorType())) {
            event.setActorType(StringUtils.isNotBlank(event.getActorId()) ? ACTOR_USER
                : ACTOR_ANONYMOUS);
        }
    }

    /**
     * API Token 调用产生的审计详情补充 token 标识与名称，便于追溯具体凭证
     */
    private String resolveDetail(AuditEvent event) {
        String detail = event.getDetail();
        if (!ACTOR_API_TOKEN.equals(event.getActorType())) {
            return ClientRequestInfo.truncate(detail, MAX_DETAIL_LENGTH);
        }
        UserSession session = currentUserSession();
        if (Objects.isNull(session) || StringUtils.isBlank(session.getTokenId())) {
            return ClientRequestInfo.truncate(detail, MAX_DETAIL_LENGTH);
        }
        try {
            JsonNode node = StringUtils.isBlank(detail)
                ? objectMapper.createObjectNode() : objectMapper.readTree(detail);
            if (!(node instanceof ObjectNode)) {
                return ClientRequestInfo.truncate(detail, MAX_DETAIL_LENGTH);
            }
            ObjectNode objectNode = (ObjectNode) node;
            objectNode.put("apiTokenId", session.getTokenId());
            objectNode.put("apiTokenName", session.getTokenName());
            return ClientRequestInfo.truncate(objectMapper.writeValueAsString(objectNode),
                MAX_DETAIL_LENGTH);
        } catch (Exception e) {
            log.warn("append api token detail failed: {}", e.getMessage());
            return ClientRequestInfo.truncate(detail, MAX_DETAIL_LENGTH);
        }
    }

    private void fillRequestContext(AuditEvent event) {
        HttpServletRequest request = ClientRequestInfo.currentRequest();
        if (Objects.isNull(request)) {
            return;
        }
        if (StringUtils.isBlank(event.getClientIp())) {
            event.setClientIp(ClientRequestInfo.getClientIp(request));
        }
        if (StringUtils.isBlank(event.getUserAgent())) {
            event.setUserAgent(ClientRequestInfo.getUserAgent(request));
        }
        if (StringUtils.isBlank(event.getRequestMethod())) {
            event.setRequestMethod(request.getMethod());
        }
        if (StringUtils.isBlank(event.getRequestUri())) {
            event.setRequestUri(ClientRequestInfo.getRequestUri(request));
        }
    }

    private String resolveTraceId(AuditEvent event) {
        if (StringUtils.isNotBlank(event.getTraceId())) {
            return event.getTraceId();
        }
        HttpServletRequest request = ClientRequestInfo.currentRequest();
        if (Objects.nonNull(request)) {
            String header = request.getHeader(TRACE_ID_HEADER);
            if (StringUtils.isNotBlank(header)) {
                return header;
            }
        }
        return MDC.get("traceId");
    }

    private void maskNode(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node instanceof ObjectNode) {
            ObjectNode objectNode = (ObjectNode) node;
            List<String> fieldNames = new ArrayList<>();
            objectNode.fieldNames().forEachRemaining(fieldNames::add);
            for (String fieldName : fieldNames) {
                if (isSensitiveField(fieldName)) {
                    objectNode.set(fieldName, TextNode.valueOf(MASK));
                } else {
                    maskNode(objectNode.get(fieldName));
                }
            }
        } else if (node instanceof ArrayNode) {
            for (JsonNode item : node) {
                maskNode(item);
            }
        }
    }

    private boolean isSensitiveField(String fieldName) {
        if (StringUtils.isBlank(fieldName)) {
            return false;
        }
        String lower = fieldName.toLowerCase(Locale.ROOT);
        if (lower.contains("password") || lower.contains("passwd") || lower.contains("pwd")
            || lower.contains("secret") || lower.contains("credential")
            || lower.contains("authorization") || lower.contains("privatekey")
            || lower.contains("apikey")) {
            return true;
        }
        return "token".equals(lower) || lower.endsWith("token")
            || "ticket".equals(lower) || lower.endsWith("ticket");
    }
}
