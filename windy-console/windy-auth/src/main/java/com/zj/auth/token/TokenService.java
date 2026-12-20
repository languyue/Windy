package com.zj.auth.token;

import cn.hutool.jwt.JWT;
import cn.hutool.jwt.JWTUtil;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import com.zj.auth.cache.CacheClient;
import com.zj.auth.config.CacheProperties;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Web 会话 JWT 的签发、校验、刷新与吊销。
 *
 * <p>支持多端同时在线：每个会话拥有独立的 sessionId（JWT jti），
 * 服务端以 {@code session:{sessionId}} 保存会话、以 {@code user_sessions:{userId}}
 * 维护用户的全部会话索引、以 {@code refresh:{refreshToken}} 映射到会话。
 * 登出只吊销当前会话，禁用、改密、重置密码则吊销全部会话。</p>
 *
 * <p>会话同时受绝对超时（登录会话有效期）与空闲超时（最近访问后空闲时长）约束，
 * 访问令牌 JWT 有效期短于会话有效期，过期后可用一次性刷新凭证换取新令牌，
 * 刷新凭证据原子消费并轮换，重复使用旧刷新凭证会被拒绝。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class TokenService {

    private static final String SESSION_KEY_PREFIX = "session:";

    private static final String USER_SESSIONS_KEY_PREFIX = "user_sessions:";

    private static final String REFRESH_KEY_PREFIX = "refresh:";

    /**
     * 令牌随机数声明，保证同一秒内多次签发的令牌字符串也不同
     */
    private static final String TOKEN_NONCE_KEY = "nonce";

    /**
     * 最近访问时间更新节流间隔，避免每次请求都回写缓存
     */
    private static final long LAST_ACCESS_UPDATE_INTERVAL = 60 * 1000L;

    private static final int REFRESH_TOKEN_BYTES = 32;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final SecretProvider secretProvider;

    private final CacheClient cacheClient;

    private final CacheProperties cacheProperties;

    public TokenService(SecretProvider secretProvider, CacheClient cacheClient,
        CacheProperties cacheProperties) {
        this.secretProvider = secretProvider;
        this.cacheClient = cacheClient;
        this.cacheProperties = cacheProperties;
    }

    public LoginResult createWebSessionToken(UserSession userSession) {
        boolean rememberMe = Boolean.TRUE.equals(userSession.getRememberMe());
        int ttlSeconds = rememberMe ? getRememberExpireSeconds() : getExpireSeconds();
        String sessionId = UUID.randomUUID().toString().replace("-", "");
        long now = System.currentTimeMillis();
        userSession.setSessionId(sessionId);
        userSession.setRememberMe(rememberMe);
        if (Objects.isNull(userSession.getCreateTime())) {
            userSession.setCreateTime(now);
        }
        userSession.setLastAccessTime(now);
        userSession.setExpireTime(now + ttlSeconds * 1000L);
        userSession.setTokenType(TokenType.WEB_SESSION);
        String refreshToken = generateRefreshToken();
        userSession.setRefreshToken(refreshToken);
        userSession.setRefreshExpireTime(userSession.getExpireTime());
        int accessSeconds = resolveAccessSeconds(ttlSeconds);
        String token = generateToken(userSession.getUserId(), sessionId, accessSeconds);
        userSession.setToken(token);
        cacheClient.set(sessionKey(sessionId), userSession, ttlSeconds);
        cacheClient.set(refreshKey(refreshToken), sessionId, ttlSeconds);
        String userSessionsKey = userSessionsKey(userSession.getUserId());
        cacheClient.addToSet(userSessionsKey, sessionId);
        cacheClient.expire(userSessionsKey, Math.max(getExpireSeconds(), getRememberExpireSeconds()));
        return new LoginResult(token, ttlSeconds, TokenType.WEB_SESSION,
            userSession.isPasswordResetRequired(), refreshToken, userSession.getRefreshExpireTime(),
            null, null);
    }

    /**
     * 校验 Web JWT 并返回服务端会话，签名、类型、签发方、版本、过期时间、空闲超时或会话任一不合法都返回 null。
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
            if (!Objects.equals(Constants.TOKEN_ISS, jwt.getPayload(Constants.TOKEN_ISS_KEY))) {
                log.info("token issuer is invalid");
                return null;
            }
            if (!Objects.equals(Constants.TOKEN_VERSION,
                jwt.getPayload(Constants.TOKEN_VERSION_KEY))) {
                log.info("token version is invalid");
                return null;
            }

            Long expireTime = getLongPayload(jwt, Constants.TOKEN_EXP_KEY);
            if (Objects.isNull(expireTime)
                || System.currentTimeMillis() / 1000 >= expireTime) {
                log.info("token is expired");
                return null;
            }

            String userId = (String) jwt.getPayload(Constants.TOKEN_SUB_KEY);
            String sessionId = (String) jwt.getPayload(Constants.TOKEN_JTI_KEY);
            if (StringUtils.isBlank(userId) || StringUtils.isBlank(sessionId)) {
                log.info("token identity is incomplete");
                return null;
            }
            UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
            if (Objects.isNull(session) || !Objects.equals(token, session.getToken())
                || !Objects.equals(userId, session.getUserId())) {
                log.info("session is invalid, user={} session={}", userId, sessionId);
                return null;
            }
            long now = System.currentTimeMillis();
            if (Objects.nonNull(session.getExpireTime()) && now >= session.getExpireTime()) {
                log.info("session is expired, user={} session={}", userId, sessionId);
                revokeSession(userId, sessionId);
                return null;
            }
            if (isIdleExpired(session, now)) {
                log.info("session is idle expired, user={} session={}", userId, sessionId);
                revokeSession(userId, sessionId);
                return null;
            }
            updateLastAccessTimeIfNeeded(session, sessionId, now);
            return session;
        } catch (Exception e) {
            log.info("parse token error", e);
            return null;
        }
    }

    /**
     * 使用一次性刷新凭证换取新的访问令牌，并轮换刷新凭证。
     *
     * <p>刷新凭证经缓存原子读取并删除，并发或多实例场景下同一刷新凭证只能成功一次；
     * 会话已过期、空闲超时、被吊销或刷新凭证与会话不匹配时一律返回刷新失败。</p>
     */
    public LoginResult refreshSession(String refreshToken) {
        if (StringUtils.isBlank(refreshToken)) {
            throw new ApiException(ErrorCode.USER_SESSION_REFRESH_INVALID);
        }
        String token = refreshToken.trim();
        String sessionId = cacheClient.getAndDelete(refreshKey(token), String.class);
        if (StringUtils.isBlank(sessionId)) {
            throw new ApiException(ErrorCode.USER_SESSION_REFRESH_INVALID);
        }
        UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
        long now = System.currentTimeMillis();
        if (Objects.isNull(session) || !Objects.equals(token, session.getRefreshToken())) {
            log.info("refresh token is invalid, session={}", sessionId);
            throw new ApiException(ErrorCode.USER_SESSION_REFRESH_INVALID);
        }
        if (Objects.nonNull(session.getExpireTime()) && now >= session.getExpireTime()) {
            log.info("session is expired on refresh, user={} session={}", session.getUserId(),
                sessionId);
            revokeSession(session.getUserId(), sessionId);
            throw new ApiException(ErrorCode.USER_SESSION_REFRESH_INVALID);
        }
        if (isIdleExpired(session, now)) {
            log.info("session is idle expired on refresh, user={} session={}",
                session.getUserId(), sessionId);
            revokeSession(session.getUserId(), sessionId);
            throw new ApiException(ErrorCode.USER_SESSION_REFRESH_INVALID);
        }
        long remainingMillis = Objects.isNull(session.getExpireTime())
            ? getExpireSeconds() * 1000L : session.getExpireTime() - now;
        int remainingSeconds = (int) Math.max(remainingMillis / 1000, 1);
        String newRefreshToken = generateRefreshToken();
        int accessSeconds = resolveAccessSeconds(remainingSeconds);
        String newToken = generateToken(session.getUserId(), sessionId, accessSeconds);
        session.setToken(newToken);
        session.setLastAccessTime(now);
        session.setRefreshToken(newRefreshToken);
        session.setRefreshExpireTime(session.getExpireTime());
        cacheClient.set(sessionKey(sessionId), session, remainingSeconds);
        cacheClient.set(refreshKey(newRefreshToken), sessionId, remainingSeconds);
        return new LoginResult(newToken, remainingSeconds, TokenType.WEB_SESSION,
            session.isPasswordResetRequired(), newRefreshToken, session.getRefreshExpireTime(),
            null, null);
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

    /**
     * 查询指定用户的单个会话，不匹配归属或会话已失效时返回 null
     */
    public UserSession getWebSession(String userId, String sessionId) {
        if (StringUtils.isBlank(sessionId)) {
            return null;
        }
        UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
        if (Objects.isNull(session)) {
            return null;
        }
        if (StringUtils.isNotBlank(userId) && !Objects.equals(userId, session.getUserId())) {
            return null;
        }
        long now = System.currentTimeMillis();
        if ((Objects.nonNull(session.getExpireTime()) && now >= session.getExpireTime())
            || isIdleExpired(session, now)) {
            revokeSession(session.getUserId(), sessionId);
            return null;
        }
        return session;
    }

    /**
     * 仅当会话属于指定用户时吊销该会话，返回是否成功吊销
     */
    public boolean revokeSessionIfOwned(String userId, String sessionId) {
        UserSession session = getWebSession(userId, sessionId);
        if (Objects.isNull(session)) {
            return false;
        }
        revokeSession(userId, sessionId);
        return true;
    }

    /**
     * 吊销指定用户的单个会话
     */
    public void revokeSession(String userId, String sessionId) {
        if (StringUtils.isBlank(sessionId)) {
            return;
        }
        UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
        if (Objects.nonNull(session) && StringUtils.isNotBlank(session.getRefreshToken())) {
            cacheClient.delete(refreshKey(session.getRefreshToken()));
        }
        cacheClient.delete(sessionKey(sessionId));
        if (StringUtils.isNotBlank(userId)) {
            cacheClient.removeFromSet(userSessionsKey(userId), sessionId);
        }
    }

    /**
     * 吊销指定用户的全部 Web 会话
     */
    public void revokeAllWebSessions(String userId) {
        if (StringUtils.isBlank(userId)) {
            return;
        }
        String userSessionsKey = userSessionsKey(userId);
        Collection<String> sessionIds = cacheClient.members(userSessionsKey);
        if (Objects.nonNull(sessionIds)) {
            for (String sessionId : sessionIds) {
                UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
                if (Objects.nonNull(session) && StringUtils.isNotBlank(session.getRefreshToken())) {
                    cacheClient.delete(refreshKey(session.getRefreshToken()));
                }
                cacheClient.delete(sessionKey(sessionId));
            }
        }
        cacheClient.delete(userSessionsKey);
    }

    /**
     * 列出用户当前全部有效会话，按创建时间倒序
     */
    public List<UserSession> listWebSessions(String userId) {
        List<UserSession> sessions = new ArrayList<>();
        if (StringUtils.isBlank(userId)) {
            return sessions;
        }
        String userSessionsKey = userSessionsKey(userId);
        Collection<String> sessionIds = cacheClient.members(userSessionsKey);
        if (Objects.isNull(sessionIds) || sessionIds.isEmpty()) {
            return sessions;
        }
        long now = System.currentTimeMillis();
        for (String sessionId : sessionIds) {
            UserSession session = cacheClient.get(sessionKey(sessionId), UserSession.class);
            if (Objects.isNull(session)) {
                cacheClient.removeFromSet(userSessionsKey, sessionId);
                continue;
            }
            if ((Objects.nonNull(session.getExpireTime()) && now >= session.getExpireTime())
                || isIdleExpired(session, now)) {
                revokeSession(userId, sessionId);
                continue;
            }
            sessions.add(session);
        }
        sessions.sort(Comparator.comparing(
            session -> Objects.isNull(session.getCreateTime()) ? 0L : session.getCreateTime(),
            Comparator.reverseOrder()));
        return sessions;
    }

    public int getExpireSeconds() {
        return cacheProperties.getExpireSeconds();
    }

    public int getRememberExpireSeconds() {
        return cacheProperties.getRememberExpireSeconds();
    }

    public long getIdleExpireMillis() {
        return cacheProperties.getIdleExpireMillis();
    }

    /**
     * 计算会话的空闲过期时间戳，未开启空闲超时时返回 null
     */
    public Long resolveIdleExpireTime(UserSession session) {
        long idleMillis = cacheProperties.getIdleExpireMillis();
        if (idleMillis <= 0 || Objects.isNull(session)) {
            return null;
        }
        Long base = Objects.nonNull(session.getLastAccessTime())
            ? session.getLastAccessTime() : session.getCreateTime();
        if (Objects.isNull(base)) {
            return null;
        }
        long idleExpireTime = base + idleMillis;
        if (Objects.nonNull(session.getExpireTime())) {
            return Math.min(idleExpireTime, session.getExpireTime());
        }
        return idleExpireTime;
    }

    private boolean isIdleExpired(UserSession session, long now) {
        long idleMillis = cacheProperties.getIdleExpireMillis();
        if (idleMillis <= 0) {
            return false;
        }
        Long base = Objects.nonNull(session.getLastAccessTime())
            ? session.getLastAccessTime() : session.getCreateTime();
        if (Objects.isNull(base)) {
            return false;
        }
        return now - base > idleMillis;
    }

    private int resolveAccessSeconds(int ttlSeconds) {
        int configured = cacheProperties.getAccessExpireSeconds();
        if (configured <= 0) {
            return Math.max(ttlSeconds, 1);
        }
        return Math.max(Math.min(configured, ttlSeconds), 1);
    }

    private void updateLastAccessTimeIfNeeded(UserSession session, String sessionId, long now) {
        Long lastAccessTime = session.getLastAccessTime();
        if (Objects.nonNull(lastAccessTime) && now - lastAccessTime <= LAST_ACCESS_UPDATE_INTERVAL) {
            return;
        }
        session.setLastAccessTime(now);
        long remainingSeconds = Objects.isNull(session.getExpireTime())
            ? getExpireSeconds() : (session.getExpireTime() - now) / 1000;
        if (remainingSeconds > 0) {
            cacheClient.set(sessionKey(sessionId), session, remainingSeconds);
        }
    }

    private String generateToken(String userId, String sessionId, int ttlSeconds) {
        long nowSeconds = System.currentTimeMillis() / 1000;
        Map<String, Object> payload = new HashMap<>();
        payload.put(Constants.TOKEN_VERSION_KEY, Constants.TOKEN_VERSION);
        payload.put(Constants.TOKEN_IAT_KEY, nowSeconds);
        payload.put(Constants.TOKEN_EXP_KEY, nowSeconds + ttlSeconds);
        payload.put(Constants.TOKEN_ISS_KEY, Constants.TOKEN_ISS);
        payload.put(Constants.TOKEN_SUB_KEY, userId);
        payload.put(Constants.TOKEN_TYPE_KEY, Constants.TOKEN_TYPE_WEB);
        payload.put(Constants.TOKEN_JTI_KEY, sessionId);
        payload.put(TOKEN_NONCE_KEY, UUID.randomUUID().toString().replace("-", ""));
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

    private String sessionKey(String sessionId) {
        return SESSION_KEY_PREFIX + sessionId;
    }

    private String userSessionsKey(String userId) {
        return USER_SESSIONS_KEY_PREFIX + userId;
    }

    private String refreshKey(String refreshToken) {
        return REFRESH_KEY_PREFIX + refreshToken;
    }

    private String generateRefreshToken() {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte value : bytes) {
            builder.append(Character.forDigit((value >> 4) & 0xF, 16));
            builder.append(Character.forDigit(value & 0xF, 16));
        }
        return builder.toString();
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
