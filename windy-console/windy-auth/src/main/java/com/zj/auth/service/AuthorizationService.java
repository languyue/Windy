package com.zj.auth.service;

import com.zj.auth.entity.UserSession;
import com.zj.auth.permission.PermissionPointRegistry;
import com.zj.common.permission.PermissionPoint;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.ResourceBO;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 统一鉴权入口。
 *
 * <p>Web 会话使用用户全部资源；API Token 的有效资源为“用户当前资源”与
 * “token 指定的资源”的交集，避免 token 越权。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class AuthorizationService {

    private final PermissionService permissionService;

    private final PermissionPointRegistry permissionPointRegistry;

    public AuthorizationService(PermissionService permissionService,
        PermissionPointRegistry permissionPointRegistry) {
        this.permissionService = permissionService;
        this.permissionPointRegistry = permissionPointRegistry;
    }

    /**
     * 计算当前会话真正可用的资源列表。
     */
    public List<ResourceBO> getAuthorizedResources(UserSession userSession) {
        List<ResourceBO> userResources = permissionService.getUserResources(userSession);
        List<String> scopeResources = userSession.getScopeResources();
        if (Objects.isNull(scopeResources)) {
            return userResources;
        }
        if (scopeResources.isEmpty()) {
            return new ArrayList<>();
        }
        Set<String> scopeResourceIds = scopeResources.stream().filter(Objects::nonNull)
            .collect(Collectors.toSet());
        return userResources.stream()
            .filter(resource -> scopeResourceIds.contains(resource.getResourceId()))
            .collect(Collectors.toList());
    }

    /**
     * 校验当前会话是否拥有访问该 URI 的权限。
     */
    public boolean isAuthorized(String requestUri, String operate, UserSession userSession) {
        if (Objects.isNull(userSession)) {
            return false;
        }
        if (permissionService.isInWhiteList(requestUri)) {
            return true;
        }
        if (permissionService.isWebSessionOnlyApi(requestUri)) {
            return Objects.equals(TokenType.WEB_SESSION, userSession.getTokenType());
        }
        if (!isOperationAllowed(userSession, operate)) {
            log.info("operation is not allowed for caller, userId={} operate={} scope={}",
                userSession.getUserId(), operate, userSession.getScopeOperates());
            return false;
        }
        if (permissionService.isPersonalApi(requestUri)) {
            return true;
        }
        List<ResourceBO> authorizedResources = getAuthorizedResources(userSession);
        if (CollectionUtils.isEmpty(authorizedResources)) {
            log.info("no authorized resource for caller, userId={} tokenType={}",
                userSession.getUserId(), userSession.getTokenType());
            return false;
        }
        PermissionPoint requiredPermission = permissionPointRegistry.resolve(requestUri, operate);
        if (Objects.nonNull(requiredPermission)
            && permissionService.matchPermission(authorizedResources, requiredPermission)) {
            return true;
        }
        return permissionService.matchResources(authorizedResources, requestUri, operate);
    }

    /**
     * API Token 的操作粒度收敛：scopeOperates 非空时只允许声明的 HTTP 方法。
     * HEAD 视为 GET 的等价读取请求，Web 会话不受影响。
     */
    private boolean isOperationAllowed(UserSession userSession, String operate) {
        if (!Objects.equals(TokenType.API_TOKEN, userSession.getTokenType())) {
            return true;
        }
        List<String> scopeOperates = userSession.getScopeOperates();
        if (CollectionUtils.isEmpty(scopeOperates) || StringUtils.isBlank(operate)) {
            return true;
        }
        String method = operate.trim().toUpperCase(Locale.ROOT);
        return scopeOperates.contains(method)
            || ("HEAD".equals(method) && scopeOperates.contains("GET"));
    }

    /**
     * 判断凭证是否受 scope 限制
     */
    public boolean isScoped(UserSession userSession) {
        return Objects.nonNull(userSession) && Objects.equals(TokenType.API_TOKEN,
            userSession.getTokenType()) && Objects.nonNull(userSession.getScopeResources());
    }
}
