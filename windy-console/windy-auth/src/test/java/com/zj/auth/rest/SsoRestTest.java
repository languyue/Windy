package com.zj.auth.rest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.audit.AuditService;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.config.SecurityProperties;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.entity.SsoState;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.provider.cas.CasIdentityProvider;
import com.zj.auth.provider.oidc.OidcIdentityProvider;
import com.zj.auth.token.TokenService;
import com.zj.contract.interaction.auth.LoginOptionsView;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.SsoExchangeRequest;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.util.Collections;
import javax.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * SSO 登录的 state 绑定 Cookie 校验与一次性交换码。
 *
 * @author guyuelan
 */
public class SsoRestTest {

  private static final String STATE_KEY_PREFIX = "sso:state:";

  private static final String FRONTEND_CALLBACK_URL = "/#/sso-callback";

  private SsoProviderConfig provider;

  private IdentityProviderRegistry identityProviderRegistry;

  private IdentityProvider identityProvider;

  private OidcIdentityProvider oidcIdentityProvider;

  private TokenService tokenService;

  private MemoryCacheClient cacheClient;

  private AuditService auditService;

  private IUserCommandRepository userRepository;

  private SsoProperties ssoProperties;

  private SecurityProperties securityProperties;

  private SsoRest ssoRest;

  @BeforeEach
  void setUp() {
    provider = new SsoProviderConfig();
    provider.setProviderId("oidc");
    provider.setProviderName("OIDC");
    provider.setType(LoginType.OIDC);
    provider.setEnabled(true);
    provider.setIssuerUri("https://idp.example.com");

    SsoProperties ssoProperties = new SsoProperties();
    ssoProperties.setFrontendCallbackUrl(FRONTEND_CALLBACK_URL);
    ssoProperties.setProviders(Collections.singletonList(provider));
    this.ssoProperties = ssoProperties;

    identityProviderRegistry = mock(IdentityProviderRegistry.class);
    identityProvider = mock(IdentityProvider.class);
    oidcIdentityProvider = mock(OidcIdentityProvider.class);
    CasIdentityProvider casIdentityProvider = mock(CasIdentityProvider.class);
    tokenService = mock(TokenService.class);
    cacheClient = new MemoryCacheClient(1000);
    auditService = mock(AuditService.class);
    userRepository = mock(IUserCommandRepository.class);
    securityProperties = new SecurityProperties();

    when(oidcIdentityProvider.buildAuthorizeUrl(eq(provider), anyString(), anyString()))
        .thenReturn("https://idp.example.com/authorize");
    when(identityProviderRegistry.getProvider(LoginType.OIDC)).thenReturn(identityProvider);
    when(identityProvider.authenticate(any())).thenReturn(normalUser());
    when(userRepository.getUserByUserId("u1")).thenReturn(normalUser());
    when(tokenService.createWebSessionToken(any())).thenReturn(
        new LoginResult("jwt-token", 604800, TokenType.WEB_SESSION, false));

    ssoRest = new SsoRest(ssoProperties, identityProviderRegistry, oidcIdentityProvider,
        casIdentityProvider, tokenService, cacheClient, auditService, userRepository,
        securityProperties);
  }

  @Test
  void authorizeShouldStoreStateAndWriteBindCookie() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.authorize("oidc", request, response);

    String header = response.getHeader("Set-Cookie");
    assertNotNull(header);
    assertTrue(header.startsWith("WINDY_SSO_BIND="));
    assertTrue(header.contains("HttpOnly"));
    assertTrue(header.contains("SameSite=Lax"));
    assertTrue(header.contains("Path=/v1/devops/sso"));
    assertFalse(header.contains("Secure"), "非 HTTPS 请求不应加 Secure");

    String cookieValue = header.substring("WINDY_SSO_BIND=".length(), header.indexOf(';'));
    int separator = cookieValue.indexOf('.');
    String state = cookieValue.substring(0, separator);
    SsoState ssoState = cacheClient.get(STATE_KEY_PREFIX + state, SsoState.class);
    assertNotNull(ssoState);
    assertEquals("oidc", ssoState.getProviderId());
    assertEquals(cookieValue, state + "." + ssoState.getBindSecret());
    assertEquals("https://idp.example.com/authorize", response.getRedirectedUrl());
  }

  @Test
  void authorizeOverHttpsShouldMarkCookieSecure() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setSecure(true);
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.authorize("oidc", request, response);

    String header = response.getHeader("Set-Cookie");
    assertNotNull(header);
    assertTrue(header.contains("Secure"));
  }

  @Test
  void callbackWithoutBindCookieShouldBeRejected() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("oidc", "code-1", null, "state-1", null, null, request, response);

    assertErrorRedirect(response);
    verify(identityProvider, never()).authenticate(any());
  }

  @Test
  void callbackWithMismatchedStateShouldNotConsumeValidState() throws Exception {
    String cookieValue = cacheState("st-1", "secret-1");
    MockHttpServletRequest request = requestWithCookie(cookieValue);
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("oidc", "code-1", null, "other-state", null, null, request, response);

    assertErrorRedirect(response);
    assertNotNull(cacheClient.get(STATE_KEY_PREFIX + "st-1", SsoState.class),
        "state 不匹配时不应消费缓存中的 state");
    verify(identityProvider, never()).authenticate(any());
  }

  @Test
  void oidcCallbackWithoutStateParameterShouldBeRejected() throws Exception {
    String cookieValue = cacheState("st-1", "secret-1");
    MockHttpServletRequest request = requestWithCookie(cookieValue);
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("oidc", "code-1", null, null, null, null, request, response);

    assertErrorRedirect(response);
    assertNotNull(cacheClient.get(STATE_KEY_PREFIX + "st-1", SsoState.class));
  }

  @Test
  void callbackShouldConsumeStateOnceAndExchangeCode() throws Exception {
    String cookieValue = cacheState("st-1", "secret-1");
    MockHttpServletRequest request = requestWithCookie(cookieValue);
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("oidc", "auth-code", null, "st-1", null, null, request, response);

    String redirect = response.getRedirectedUrl();
    assertNotNull(redirect);
    assertTrue(redirect.startsWith(FRONTEND_CALLBACK_URL + "?code="));
    assertNull(cacheClient.get(STATE_KEY_PREFIX + "st-1", SsoState.class), "state 必须被原子消费");
    verify(tokenService, never()).createWebSessionToken(any());
    verify(auditService, never()).record(any());

    String exchangeCode = redirect.substring(redirect.indexOf("code=") + "code=".length());
    SsoExchangeRequest exchangeRequest = new SsoExchangeRequest();
    exchangeRequest.setCode(exchangeCode);
    ResponseMeta<LoginResult> result = ssoRest.exchange(exchangeRequest);
    assertNotNull(result.getData());
    assertEquals("jwt-token", result.getData().getToken());
    verify(tokenService).createWebSessionToken(any());
    verify(auditService, atLeastOnce()).record(any());
    ApiException replay = assertThrows(ApiException.class, () -> ssoRest.exchange(exchangeRequest));
    assertEquals(ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(), replay.getCode());
  }

  @Test
  void replayCallbackWithConsumedStateShouldBeRejected() throws Exception {
    String cookieValue = cacheState("st-1", "secret-1");
    MockHttpServletRequest request = requestWithCookie(cookieValue);
    MockHttpServletResponse firstResponse = new MockHttpServletResponse();
    ssoRest.callback("oidc", "auth-code", null, "st-1", null, null, request, firstResponse);
    assertNotNull(firstResponse.getRedirectedUrl());
    assertTrue(firstResponse.getRedirectedUrl().contains("?code="));

    MockHttpServletResponse replayResponse = new MockHttpServletResponse();
    ssoRest.callback("oidc", "auth-code", null, "st-1", null, null, request, replayResponse);

    assertErrorRedirect(replayResponse);
    verify(identityProvider, times(1)).authenticate(any());
  }

  @Test
  void loginOptionsShouldReflectSsoOnlySwitch() {
    LoginOptionsView enabled = ssoRest.getLoginOptions().getData();
    assertTrue(enabled.getLocalLoginEnabled());

    securityProperties.getLogin().setSsoOnly(true);
    LoginOptionsView disabled = ssoRest.getLoginOptions().getData();
    assertFalse(disabled.getLocalLoginEnabled());
  }

  @Test
  void exchangeShouldCreateSessionWithLatestUserAndRejectDisabledUser() throws Exception {
    String cookieValue = cacheState("st-1", "secret-1");
    MockHttpServletRequest request = requestWithCookie(cookieValue);
    MockHttpServletResponse response = new MockHttpServletResponse();
    ssoRest.callback("oidc", "auth-code", null, "st-1", null, null, request, response);
    String redirect = response.getRedirectedUrl();
    String exchangeCode = redirect.substring(redirect.indexOf("code=") + "code=".length());

    UserBO disabled = normalUser();
    disabled.setStatus(0);
    when(userRepository.getUserByUserId("u1")).thenReturn(disabled);
    SsoExchangeRequest exchangeRequest = new SsoExchangeRequest();
    exchangeRequest.setCode(exchangeCode);

    ApiException exception = assertThrows(ApiException.class, () -> ssoRest.exchange(exchangeRequest));
    assertEquals(ErrorCode.USER_WAS_BLOCKED.getCode(), exception.getCode());
    verify(tokenService, never()).createWebSessionToken(any());
  }

  @Test
  void providerErrorShouldRedirectToFrontendWithError() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("oidc", null, null, null, "access_denied", "user denied", request, response);

    assertErrorRedirect(response);
    verify(identityProvider, never()).authenticate(any());
  }

  @Test
  void unknownProviderCallbackShouldRedirectWithError() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();

    ssoRest.callback("missing", "code-1", null, "state-1", null, null, request, response);

    assertErrorRedirect(response);
  }

  private String cacheState(String state, String bindSecret) {
    SsoState ssoState = new SsoState();
    ssoState.setProviderId("oidc");
    ssoState.setNonce("nonce-1");
    ssoState.setBindSecret(bindSecret);
    ssoState.setCreateTime(System.currentTimeMillis());
    cacheClient.set(STATE_KEY_PREFIX + state, ssoState, 300);
    return state + "." + bindSecret;
  }

  private static MockHttpServletRequest requestWithCookie(String cookieValue) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setCookies(new Cookie("WINDY_SSO_BIND", cookieValue));
    return request;
  }

  private static void assertErrorRedirect(MockHttpServletResponse response) {
    String redirect = response.getRedirectedUrl();
    assertNotNull(redirect);
    assertTrue(redirect.startsWith(FRONTEND_CALLBACK_URL + "?error="),
        "回调失败应跳转前端回调页并携带 error 参数: " + redirect);
    assertTrue(redirect.contains("&message="));
  }

  private static UserBO normalUser() {
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    user.setStatus(1);
    return user;
  }
}
