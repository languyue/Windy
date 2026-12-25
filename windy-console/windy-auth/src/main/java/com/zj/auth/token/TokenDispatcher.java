package com.zj.auth.token;

import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 按凭证前缀分派到对应的校验器。
 *
 * <p>API Token 以 {@code wdy_} 开头，其余按 Web 会话 JWT 处理。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class TokenDispatcher {

    private final TokenService tokenService;

    private final JwtSessionTokenVerifier jwtSessionTokenVerifier;

    private final ApiTokenVerifier apiTokenVerifier;

    public TokenDispatcher(TokenService tokenService,
        JwtSessionTokenVerifier jwtSessionTokenVerifier, ApiTokenVerifier apiTokenVerifier) {
        this.tokenService = tokenService;
        this.jwtSessionTokenVerifier = jwtSessionTokenVerifier;
        this.apiTokenVerifier = apiTokenVerifier;
    }

    /**
     * 解析请求中的凭证，匿名请求返回 null。
     */
    public CallerContext resolve(HttpServletRequest request) {
        String token = tokenService.resolveToken(request);
        if (StringUtils.isBlank(token)) {
            return null;
        }
        UserSession userSession;
        if (token.startsWith(Constants.API_TOKEN_PREFIX)) {
            userSession = apiTokenVerifier.verify(token);
        } else {
            userSession = jwtSessionTokenVerifier.verify(token);
        }
        return CallerContext.of(userSession);
    }
}
