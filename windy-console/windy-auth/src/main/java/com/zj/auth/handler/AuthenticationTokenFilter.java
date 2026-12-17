package com.zj.auth.handler;

import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.auth.service.PermissionService;
import com.zj.auth.token.CallerContext;
import com.zj.auth.token.TokenDispatcher;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.WireJson;
import com.zj.contract.model.rpc.ResponseMeta;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 统一凭证解析过滤器，支持 Web 会话 JWT 与 API Token。
 *
 * <p>白名单请求允许匿名通过，其余请求必须携带有效凭证；
 * 被标记为需要重置密码的本地登录账号只允许访问改密与登出相关接口。
 * API Token 与 SSO 会话不携带本地密码，不做强制改密拦截，避免无法完成改密的死锁。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class AuthenticationTokenFilter extends OncePerRequestFilter {

    private static final AntPathMatcher PATH_MATCHER = new AntPathMatcher();

    /**
     * 需要重置密码时仍然放行的接口
     */
    private static final List<String> PASSWORD_RESET_ALLOWED = Arrays.asList(
        Constants.USER_DETAIL_URL,
        Constants.USER_LOGOUT_URL,
        Constants.USER_PASSWORD_URL_PATTERN);

    private final TokenDispatcher tokenDispatcher;

    private final PermissionService permissionService;

    public AuthenticationTokenFilter(TokenDispatcher tokenDispatcher,
        PermissionService permissionService) {
        this.tokenDispatcher = tokenDispatcher;
        this.permissionService = permissionService;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
        FilterChain filterChain) throws ServletException, IOException {
        UserSession userSession;
        try {
            CallerContext callerContext = tokenDispatcher.resolve(request);
            userSession = Objects.isNull(callerContext) ? null : callerContext.getUserSession();
        } catch (CommonException e) {
            writeResponse(response, e.getHttpStatus(), e.getCode(), e.getMsg());
            return;
        } catch (Exception e) {
            log.error("resolve token error", e);
            writeResponse(response, HttpStatus.INTERNAL_SERVER_ERROR.value(),
                ErrorCode.ERROR.getCode(), ErrorCode.ERROR.getMessage());
            return;
        }

        String requestUri = request.getRequestURI();
        if (!permissionService.isInWhiteList(requestUri) && Objects.isNull(userSession)) {
            writeResponse(response, HttpStatus.FORBIDDEN.value(), ErrorCode.USER_TOKEN_INVALID.getCode(),
                ErrorCode.USER_TOKEN_INVALID.getMessage());
            return;
        }

        if (Objects.nonNull(userSession) && isLocalWebSession(userSession)
            && userSession.isPasswordResetRequired() && !isPasswordResetAllowed(requestUri)) {
            writeResponse(response, HttpStatus.FORBIDDEN.value(),
                ErrorCode.USER_PASSWORD_RESET_REQUIRED.getCode(),
                ErrorCode.USER_PASSWORD_RESET_REQUIRED.getMessage());
            return;
        }

        // anonymous 已被禁用，白名单匿名请求也需要一个 Authentication 占位，
        // 否则 FilterSecurityInterceptor 会在 permitAll 前抛未登录异常
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (Objects.isNull(authentication)) {
            UsernamePasswordAuthenticationToken authenticationToken =
                new UsernamePasswordAuthenticationToken(userSession, null, Collections.emptyList());
            authenticationToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authenticationToken);
        }

        filterChain.doFilter(request, response);
    }

    /**
     * 强制改密只约束本地密码登录的 Web 会话
     */
    private boolean isLocalWebSession(UserSession userSession) {
        if (!Objects.equals(TokenType.WEB_SESSION, userSession.getTokenType())) {
            return false;
        }
        return Objects.isNull(userSession.getLoginType())
            || Objects.equals(LoginType.LOCAL, userSession.getLoginType());
    }

    private boolean isPasswordResetAllowed(String requestUri) {
        return PASSWORD_RESET_ALLOWED.stream()
            .anyMatch(allowedUri -> PATH_MATCHER.match(allowedUri, requestUri));
    }

    private void writeResponse(HttpServletResponse response, int httpStatus, String code, String message)
        throws IOException {
        response.setStatus(httpStatus);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(Constants.JSON_MEDIA_TYPE);
        PrintWriter writer = response.getWriter();
        writer.print(WireJson.write(new ResponseMeta(code, message, null)));
        writer.flush();
    }
}
