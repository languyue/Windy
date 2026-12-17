package com.zj.auth.token;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import cn.hutool.jwt.JWTUtil;
import cn.hutool.jwt.signers.JWTSigner;
import cn.hutool.jwt.signers.JWTSignerUtil;
import com.zj.auth.config.CacheProperties;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.auth.service.DefaultMemoryCache;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.UserBO;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Web 会话 JWT 的签发、校验与吊销。
 *
 * @author guyuelan
 */
public class TokenServiceTest {

  private static final String SECRET = "0123456789abcdef0123456789abcdef";

  private static final String OTHER_SECRET = "fedcba9876543210fedcba9876543210";

  private static final int EXPIRE_SECONDS = 120;

  private TokenService tokenService;

  @BeforeEach
  void setUp() throws Exception {
    SecretProvider secretProvider = new SecretProvider();
    Field envSecret = SecretProvider.class.getDeclaredField("envSecret");
    envSecret.setAccessible(true);
    envSecret.set(secretProvider, SECRET);
    secretProvider.initTokenSecret();

    CacheProperties cacheProperties = new CacheProperties();
    cacheProperties.setExpire(EXPIRE_SECONDS);
    tokenService = new TokenService(secretProvider, new DefaultMemoryCache(EXPIRE_SECONDS),
        cacheProperties);
  }

  @Test
  void createTokenShouldBeVerifiableAndCacheSession() {
    LoginResult result = tokenService.createWebSessionToken(new UserSession(user("u1", 0)));

    assertTrue(result.getToken().startsWith("eyJ"), "Web token 必须是 JWT");
    assertEquals(EXPIRE_SECONDS, result.getExpireTime());
    assertEquals(TokenType.WEB_SESSION, result.getTokenType());
    assertFalse(result.getPasswordResetRequired());

    UserSession verified = tokenService.verifyWebToken(result.getToken());
    assertNotNull(verified);
    assertEquals("u1", verified.getUserId());
    assertEquals(result.getToken(), verified.getToken());
    assertTrue(verified.getExpireTime() > System.currentTimeMillis());
  }

  @Test
  void passwordResetRequiredShouldBePropagated() {
    LoginResult result = tokenService.createWebSessionToken(new UserSession(user("u1", 1)));

    assertTrue(result.getPasswordResetRequired(), "存量密码升级后必须要求先改密");
  }

  @Test
  void loginAgainShouldInvalidatePreviousToken() {
    String firstToken = tokenService.createWebSessionToken(new UserSession(user("u1", 0)))
        .getToken();
    String secondToken = tokenService.createWebSessionToken(new UserSession(user("u1", 0)))
        .getToken();

    assertNull(tokenService.verifyWebToken(firstToken), "重新登录后旧 token 必须立即失效");
    assertNotNull(tokenService.verifyWebToken(secondToken));
  }

  @Test
  void revokedSessionShouldBeRejected() {
    String token = tokenService.createWebSessionToken(new UserSession(user("u1", 0))).getToken();
    tokenService.revokeWebSession("u1");

    assertNull(tokenService.verifyWebToken(token), "吊销后 token 不得再通过校验");
  }

  @Test
  void tokenWithoutTypeShouldBeRejected() {
    Map<String, Object> payload = basePayload("u1", System.currentTimeMillis() / 1000 + 60);
    String token = sign(SECRET, payload);

    assertNull(tokenService.verifyWebToken(token), "无 typ 的历史 token 一律视为无效");
  }

  @Test
  void expiredTokenShouldBeRejected() {
    tokenService.createWebSessionToken(new UserSession(user("u1", 0)));
    Map<String, Object> payload = basePayload("u1", System.currentTimeMillis() / 1000 - 5);
    payload.put(Constants.TOKEN_TYPE_KEY, Constants.TOKEN_TYPE_WEB);
    String token = sign(SECRET, payload);

    assertNull(tokenService.verifyWebToken(token), "过期 token 必须被拒绝");
  }

  @Test
  void tokenSignedByOtherSecretShouldBeRejected() {
    Map<String, Object> payload = basePayload("u1", System.currentTimeMillis() / 1000 + 60);
    payload.put(Constants.TOKEN_TYPE_KEY, Constants.TOKEN_TYPE_WEB);
    String token = sign(OTHER_SECRET, payload);

    assertNull(tokenService.verifyWebToken(token), "签名不匹配的 token 必须被拒绝");
  }

  @Test
  void resolveTokenShouldSupportBearerHeader() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    assertNull(tokenService.resolveToken(request));

    request.addHeader(Constants.AUTHORIZATION_KEY, "Basic abc");
    assertNull(tokenService.resolveToken(request));

    MockHttpServletRequest bearerRequest = new MockHttpServletRequest();
    bearerRequest.addHeader(Constants.AUTHORIZATION_KEY, Constants.TOKEN_PREFIX + "abc");
    assertEquals("abc", tokenService.resolveToken(bearerRequest));
  }

  @Test
  void resolveWebSessionShouldIgnoreApiToken() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(Constants.AUTHORIZATION_KEY,
        Constants.TOKEN_PREFIX + Constants.API_TOKEN_PREFIX + "abc");

    assertNull(tokenService.resolveWebSession(request), "API Token 不进入 Web 会话解析");
  }

  private static Map<String, Object> basePayload(String userId, long expireSeconds) {
    Map<String, Object> payload = new HashMap<>();
    payload.put(Constants.TOKEN_SUB_KEY, userId);
    payload.put(Constants.TOKEN_EXP_KEY, expireSeconds);
    return payload;
  }

  private static String sign(String secret, Map<String, Object> payload) {
    JWTSigner signer = JWTSignerUtil.hs256(secret.getBytes(StandardCharsets.UTF_8));
    return JWTUtil.createToken(payload, signer);
  }

  private static UserBO user(String userId, int passwordResetRequired) {
    UserBO user = new UserBO();
    user.setUserId(userId);
    user.setUserName("windy");
    user.setPasswordResetRequired(passwordResetRequired);
    return user;
  }
}
