package com.zj.auth.token;

import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTUtil;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import com.zj.auth.config.CacheProperties;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.auth.service.ISessionCache;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.TokenType;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Web 会话 JWT 的签发、校验与吊销。
 *
 * <p>JWT 只承载用户标识与过期时间，登录态仍由服务端会话缓存决定，
 * 因此重复登录会使旧 token 立即失效。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class TokenService {

    private static final int DEFAULT_EXPIRE_SECONDS = 86400;

    private final SecretProvider secretProvider;

    private final ISessionCache sessionCache;

    private final CacheProperties cacheProperties;

    public TokenService(SecretProvider secretProvider, ISessionCache sessionCache,
        CacheProperties cacheProperties) {
        this.secretProvider = secretProvider;
        this.sessionCache = sessionCache;
        this.cacheProperties = cacheProperties;
    }

    public LoginResult createWebSessionToken(UserSession userSession) {
        String tokenId = UUID.randomUUID().toString().replace("-", "");
        String token = generateToken(userSession.getUserId(), tokenId);
        userSession.setToken(token);
        userSession.setTokenType(TokenType.WEB_SESSION);
        userSession.setExpireTime(System.currentTimeMillis() + getExpireSeconds() * 1000L);
        sessionCache.setCacheValue(userSession.getUserId(), userSession);
        return new LoginResult(token, getExpireSeconds(), TokenType.WEB_SESSION,
            userSession.isPasswordResetRequired());
    }

    /**
     * 校验 Web JWT 并返回服务端会话，签名、类型、过期时间或会话任一不合法都返回 null。
     */
    public UserSession verifyWebToken(String token) {
        if (StringUtils.isBlank(token) || !verifySignature(token)) {
            return null;
        }
        try {
            JWT jwt = JWTUtil.parseToken(token);
            if (!Objects.equals(Constants.TOKEN_TYPE_WEB,
                jwt.getPayload(Constants.TOKEN_TYPE_KEY))) {
                log.info("token type is not web session");
                return null;
            }

            Long expireTime = getLongPayload(jwt, Constants.TOKEN_EXP_KEY);
            if (Objects.isNull(expireTime)
                || System.currentTimeMillis() / 1000 >= expireTime) {
                log.info("token is expired");
                return null;
            }

            String userId = (String) jwt.getPayload(Constants.TOKEN_SUB_KEY);
            UserSession session = sessionCache.getCacheValue(userId);
            if (Objects.isNull(session) || !Objects.equals(token, session.getToken())) {
                log.info("session is invalid, user={}", userId);
                return null;
            }
            return session;
        } catch (Exception e) {
            log.info("parse token error", e);
            return null;
        }
    }

    /**
     * 从请求头解析 Web 会话，API Token 不在此处理。
     */
    public UserSession resolveWebSession(HttpServletRequest request) {
        String token = resolveToken(request);
        if (StringUtils.isBlank(token) || token.startsWith(Constants.API_TOKEN_PREFIX)) {
            return null;
        }
        return verifyWebToken(token);
    }

    public String resolveToken(HttpServletRequest request) {
        String authTokenValue = request.getHeader(Constants.AUTHORIZATION_KEY);
        if (StringUtils.isBlank(authTokenValue) || !authTokenValue.startsWith(Constants.TOKEN_PREFIX)) {
            return null;
        }
        return authTokenValue.substring(Constants.TOKEN_PREFIX.length()).trim();
    }

    public void revokeWebSession(String userId) {
        sessionCache.removeCache(userId);
    }

    public int getExpireSeconds() {
        Integer expire = cacheProperties.getExpire();
        return Objects.isNull(expire) || expire <= 0 ? DEFAULT_EXPIRE_SECONDS : expire;
    }

    private String generateToken(String userId, String tokenId) {
        long now = System.currentTimeMillis();
        Map<String, Object> payload = new HashMap<>();
        payload.put(Constants.TOKEN_VERSION_KEY, Constants.TOKEN_VERSION);
        payload.put(Constants.TOKEN_IAT_KEY, now);
        payload.put(Constants.TOKEN_EXP_KEY, now / 1000 + getExpireSeconds());
        payload.put(Constants.TOKEN_ISS_KEY, Constants.TOKEN_ISS);
        payload.put(Constants.TOKEN_SUB_KEY, userId);
        payload.put(Constants.TOKEN_TYPE_KEY, Constants.TOKEN_TYPE_WEB);
        payload.put(Constants.TOKEN_JTI_KEY, tokenId);
        JWTSigner jwtSigner = JWTSignerUtil.hs256(
            secretProvider.getSecret().getBytes(StandardCharsets.UTF_8));
        return JWTUtil.createToken(payload, jwtSigner);
    }

    private boolean verifySignature(String token) {
        try {
            JWTSigner jwtSigner = JWTSignerUtil.hs256(
                secretProvider.getSecret().getBytes(StandardCharsets.UTF_8));
            return JWTUtil.verify(token, jwtSigner);
        } catch (Exception e) {
            log.info("verify token error", e);
            return false;
        }
    }

    private static Long getLongPayload(JWT jwt, String key) {
        Object value = jwt.getPayload(key);
        if (Objects.isNull(value)) {
            return null;
        }
        if (value instanceof Number) {
            return ((Number) value).longValue();
        }
        return Long.valueOf(String.valueOf(value));
    }
}
