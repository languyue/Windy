package com.zj.auth.handler;

import com.zj.auth.entity.UserSession;
import com.zj.auth.service.AuthorizationService;
import com.zj.contract.support.exception.ErrorCode;
import java.util.Collection;
import java.util.Objects;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDecisionManager;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.ConfigAttribute;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.FilterInvocation;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class UserAccessDecisionManager implements AccessDecisionManager {
    private final AuthorizationService authorizationService;

    public UserAccessDecisionManager(AuthorizationService authorizationService) {
        this.authorizationService = authorizationService;
    }

    @Override
    public void decide(Authentication authentication, Object object, Collection<ConfigAttribute> configAttributes) throws AccessDeniedException, InsufficientAuthenticationException {
        FilterInvocation fi = (FilterInvocation) object;
        if (Objects.isNull(authentication) || Objects.isNull(authentication.getPrincipal())) {
            // 白名单匿名请求的占位凭证，交由 permitAll 放行
            return;
        }
        if (!(authentication.getPrincipal() instanceof UserSession)) {
            throw new InsufficientAuthenticationException(ErrorCode.USER_TOKEN_INVALID.getMessage());
        }

        UserSession userSession = (UserSession) authentication.getPrincipal();

        HttpServletRequest request = fi.getRequest();
        boolean authCheck = authorizationService.isAuthorized(request.getRequestURI(), request.getMethod(),
                userSession);
        if (!authCheck) {
            throw new AccessDeniedException(ErrorCode.USER_NOT_HAVE_PERMISSION.getMessage());
        }
    }

    @Override
    public boolean supports(ConfigAttribute configAttribute) {
        return true;
    }

    @Override
    public boolean supports(Class<?> aClass) {
        return FilterInvocation.class.isAssignableFrom(aClass);
    }
}
