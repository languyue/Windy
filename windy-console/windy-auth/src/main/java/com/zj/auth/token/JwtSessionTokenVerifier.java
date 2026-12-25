package com.zj.auth.token;

import com.zj.auth.entity.UserSession;
import com.zj.contract.interaction.auth.TokenType;
import org.springframework.stereotype.Component;

/**
 * Web 会话 JWT 校验器。
 *
 * @author guyuelan
 */
@Component
public class JwtSessionTokenVerifier implements TokenVerifier {

    private final TokenService tokenService;

    public JwtSessionTokenVerifier(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    public TokenType type() {
        return TokenType.WEB_SESSION;
    }

    @Override
    public UserSession verify(String token) {
        return tokenService.verifyWebToken(token);
    }
}
