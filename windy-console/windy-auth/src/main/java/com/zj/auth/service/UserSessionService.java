package com.zj.auth.service;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.entity.UserSession;
import com.zj.auth.token.TokenService;
import com.zj.contract.interaction.auth.UserSessionView;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 多端登录会话管理：当前用户的自助会话管理与管理员强制下线。
 *
 * @author guyuelan
 */
@Service
public class UserSessionService {

    private final TokenService tokenService;

    private final AuditService auditService;

    public UserSessionService(TokenService tokenService, AuditService auditService) {
        this.tokenService = tokenService;
        this.auditService = auditService;
    }

    /**
     * 列出当前用户全部有效会话，并标记当前请求使用的会话
     */
    public List<UserSessionView> listSessions() {
        UserSession current = currentSession();
        List<UserSession> sessions = tokenService.listWebSessions(current.getUserId());
        return toViews(sessions, current);
    }

    /**
     * 吊销当前用户的指定会话，会话不存在或不属于当前用户时返回不存在错误
     */
    public Boolean revokeSession(String sessionId) {
        UserSession current = currentSession();
        boolean revoked = tokenService.revokeSessionIfOwned(current.getUserId(), sessionId);
        if (!revoked) {
            throw new ApiException(ErrorCode.USER_SESSION_NOT_FIND);
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("sessionId", sessionId);
        detail.put("currentSession", Objects.equals(current.getSessionId(), sessionId));
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.session.revoke")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType("SESSION")
            .setTargetId(sessionId)
            .setTargetName(current.getUsername())
            .setDetail(auditService.serializeDetail(detail)));
        return true;
    }

    /**
     * 吊销当前用户的全部 Web 会话，即全端下线
     */
    public Boolean revokeAllSessions() {
        UserSession current = currentSession();
        tokenService.revokeAllWebSessions(current.getUserId());
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.session.revoke_all")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType("USER")
            .setTargetId(current.getUserId())
            .setTargetName(current.getUsername()));
        return true;
    }

    /**
     * 管理员查看指定用户的有效会话
     */
    public List<UserSessionView> listUserSessions(String userId) {
        if (StringUtils.isBlank(userId)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        UserSession current = AuditService.currentUserSession();
        List<UserSession> sessions = tokenService.listWebSessions(userId);
        return toViews(sessions, current);
    }

    /**
     * 管理员强制下线指定用户的单个会话
     */
    public Boolean revokeUserSession(String userId, String sessionId) {
        boolean revoked = tokenService.revokeSessionIfOwned(userId, sessionId);
        if (!revoked) {
            throw new ApiException(ErrorCode.USER_SESSION_NOT_FIND);
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("sessionId", sessionId);
        detail.put("userId", userId);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.session.admin_revoke")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.HIGH)
            .setTargetType("USER")
            .setTargetId(userId)
            .setDetail(auditService.serializeDetail(detail)));
        return true;
    }

    /**
     * 管理员强制下线指定用户的全部会话
     */
    public Boolean revokeAllUserSessions(String userId) {
        tokenService.revokeAllWebSessions(userId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("userId", userId);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.session.admin_revoke_all")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.HIGH)
            .setTargetType("USER")
            .setTargetId(userId)
            .setDetail(auditService.serializeDetail(detail)));
        return true;
    }

    private List<UserSessionView> toViews(List<UserSession> sessions, UserSession current) {
        List<UserSessionView> views = new ArrayList<>(sessions.size());
        for (UserSession session : sessions) {
            UserSessionView view = new UserSessionView();
            view.setSessionId(session.getSessionId());
            view.setUserId(session.getUserId());
            view.setUserName(session.getUsername());
            view.setLoginIp(session.getLoginIp());
            view.setUserAgent(session.getUserAgent());
            view.setLoginType(session.getLoginType());
            view.setRememberMe(Boolean.TRUE.equals(session.getRememberMe()));
            view.setCreateTime(session.getCreateTime());
            view.setLastAccessTime(session.getLastAccessTime());
            view.setExpireTime(session.getExpireTime());
            view.setIdleExpireTime(tokenService.resolveIdleExpireTime(session));
            boolean isCurrent = Objects.nonNull(current)
                && Objects.equals(current.getSessionId(), session.getSessionId())
                && Objects.equals(current.getUserId(), session.getUserId());
            view.setCurrent(isCurrent);
            views.add(view);
        }
        return views;
    }

    private UserSession currentSession() {
        UserSession current = AuditService.currentUserSession();
        if (Objects.isNull(current)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        return current;
    }
}
