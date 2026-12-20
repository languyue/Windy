package com.zj.auth.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.hutool.jwt.JWTUtil;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.config.CacheProperties;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 刷新凭证轮换、空闲超时、绝对超时与并发刷新原子性。
 *
 * @author guyuelan
 */
public class TokenServiceRefreshTest {

  private static final String SECRET = "0123456789abcdef0123456789abcdef";

  private CacheProperties cacheProperties;

  private MemoryCacheClient cacheClient;

  private TokenService tokenService;

  @BeforeEach
  void setUp() throws Exception {
    SecretProvider secretProvider = new SecretProvider();
    Field envSecret = SecretProvider.class.getDeclaredField("envSecret");
    envSecret.setAccessible(true);
    envSecret.set(secretProvider, SECRET);
    secretProvider.initTokenSecret();

    cacheProperties = new CacheProperties();
    cacheProperties.setExpire(120);
    cacheClient = new MemoryCacheClient(1000);
    tokenService = new TokenService(secretProvider, cacheClient, cacheProperties);
  }

  @Test
  void createShouldIssueRefreshTokenAndShorterAccessToken() {
    cacheProperties.setExpire(7200);
    LoginResult result = tokenService.createWebSessionToken(new UserSession(user("u1")));

    assertNotNull(result.getRefreshToken());
    assertTrue(result.getRefreshToken().length() >= 32);
    assertNotNull(result.getRefreshExpireTime());
    assertEquals(7200, result.getExpireTime());

    long iat = ((Number) JWTUtil.parseToken(result.getToken())
        .getPayload(Constants.TOKEN_IAT_KEY)).longValue();
    long exp = ((Number) JWTUtil.parseToken(result.getToken())
        .getPayload(Constants.TOKEN_EXP_KEY)).longValue();
    assertEquals(1800, exp - iat, "accessExpire 默认取 30 分钟与会话有效期的较小值");
  }

  @Test
  void refreshShouldRotateTokenAndRefreshToken() {
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    UserSession session = tokenService.verifyWebToken(original.getToken());
    assertNotNull(session);

    LoginResult refreshed = tokenService.refreshSession(original.getRefreshToken());

    assertNotNull(refreshed.getToken());
    assertNotEquals(original.getToken(), refreshed.getToken());
    assertNotEquals(original.getRefreshToken(), refreshed.getRefreshToken());
    assertEquals(original.getRefreshExpireTime(), refreshed.getRefreshExpireTime(),
        "刷新不得延长会话绝对过期时间");
    assertTrue(refreshed.getExpireTime() <= 120 && refreshed.getExpireTime() > 0);
    assertNotNull(tokenService.verifyWebToken(refreshed.getToken()));
    assertNull(tokenService.verifyWebToken(original.getToken()), "旧访问令牌应随刷新失效");
  }

  @Test
  void refreshTokenShouldBeOneTimeUse() {
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    tokenService.refreshSession(original.getRefreshToken());

    ApiException exception = assertThrows(ApiException.class,
        () -> tokenService.refreshSession(original.getRefreshToken()));

    assertEquals(ErrorCode.USER_SESSION_REFRESH_INVALID.getCode(), exception.getCode());
  }

  @Test
  void refreshWithBlankOrUnknownTokenShouldFail() {
    assertRefreshInvalid(null);
    assertRefreshInvalid(" ");
    assertRefreshInvalid("not-a-refresh-token");
  }

  @Test
  void revokedSessionShouldRejectRefresh() {
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    tokenService.revokeAllWebSessions("u1");

    assertRefreshInvalid(original.getRefreshToken());
  }

  @Test
  void absoluteExpiredSessionShouldRejectRefreshAndRevoke() {
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    UserSession session = cacheClient.get("session:" + sessionIdOf(original), UserSession.class);
    session.setExpireTime(System.currentTimeMillis() - 1000);
    cacheClient.set("session:" + session.getSessionId(), session, 120);

    assertRefreshInvalid(original.getRefreshToken());
    assertNull(cacheClient.get("session:" + session.getSessionId(), UserSession.class));
  }

  @Test
  void idleExpiredSessionShouldRejectAccessAndRefresh() {
    cacheProperties.setIdle(1);
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    String sessionId = sessionIdOf(original);
    UserSession session = cacheClient.get("session:" + sessionId, UserSession.class);
    session.setLastAccessTime(System.currentTimeMillis() - 5000);
    cacheClient.set("session:" + sessionId, session, 120);

    assertNull(tokenService.verifyWebToken(original.getToken()), "空闲超时的会话不得继续访问");
    assertRefreshInvalid(original.getRefreshToken());
  }

  @Test
  void idleExpireTimeShouldBeMinOfLastAccessAndAbsoluteExpire() {
    cacheProperties.setIdle(60);
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    UserSession session = cacheClient.get("session:" + sessionIdOf(original), UserSession.class);

    Long idleExpireTime = tokenService.resolveIdleExpireTime(session);

    assertNotNull(idleExpireTime);
    assertTrue(idleExpireTime <= session.getExpireTime());
    assertEquals(session.getLastAccessTime() + 60_000L, idleExpireTime.longValue());
  }

  @Test
  void concurrentRefreshShouldSucceedExactlyOnce() throws Exception {
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));
    int threads = 8;
    ExecutorService executor = Executors.newFixedThreadPool(threads);
    CountDownLatch start = new CountDownLatch(1);
    AtomicInteger success = new AtomicInteger();
    AtomicInteger failure = new AtomicInteger();
    List<Throwable> errors = new ArrayList<>();
    for (int i = 0; i < threads; i++) {
      executor.execute(() -> {
        try {
          start.await();
          tokenService.refreshSession(original.getRefreshToken());
          success.incrementAndGet();
        } catch (ApiException e) {
          assertEquals(ErrorCode.USER_SESSION_REFRESH_INVALID.getCode(), e.getCode());
          failure.incrementAndGet();
        } catch (Throwable t) {
          errors.add(t);
        }
      });
    }
    start.countDown();
    executor.shutdown();
    assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));

    assertTrue(errors.isEmpty(), "不应出现非预期异常: " + errors);
    assertEquals(1, success.get(), "同一刷新凭证并发使用时只能成功一次");
    assertEquals(threads - 1, failure.get());
  }

  @Test
  void concurrentRefreshOnSharedCacheAcrossInstancesShouldSucceedOnce() throws Exception {
    SecretProvider secretProvider = new SecretProvider();
    Field envSecret = SecretProvider.class.getDeclaredField("envSecret");
    envSecret.setAccessible(true);
    envSecret.set(secretProvider, SECRET);
    secretProvider.initTokenSecret();
    TokenService anotherInstance = new TokenService(secretProvider, cacheClient, cacheProperties);
    LoginResult original = tokenService.createWebSessionToken(new UserSession(user("u1")));

    LoginResult refreshed = anotherInstance.refreshSession(original.getRefreshToken());

    assertNotNull(refreshed.getToken());
    assertNotNull(tokenService.verifyWebToken(refreshed.getToken()),
        "多实例共享缓存时另一实例签发的令牌应能通过校验");
    assertRefreshInvalid(original.getRefreshToken());
  }

  private void assertRefreshInvalid(String refreshToken) {
    ApiException exception = assertThrows(ApiException.class,
        () -> tokenService.refreshSession(refreshToken));
    assertEquals(ErrorCode.USER_SESSION_REFRESH_INVALID.getCode(), exception.getCode());
  }

  private String sessionIdOf(LoginResult result) {
    return tokenService.verifyWebToken(result.getToken()).getSessionId();
  }

  private static UserBO user(String userId) {
    UserBO user = new UserBO();
    user.setUserId(userId);
    user.setUserName("windy");
    user.setPasswordResetRequired(0);
    return user;
  }
}
