package com.zj.auth.handler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.auth.entity.UserSession;
import com.zj.auth.service.PermissionService;
import com.zj.auth.token.CallerContext;
import com.zj.auth.token.TokenDispatcher;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.UserBO;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * 凭证解析过滤器的安全行为。
 *
 * @author guyuelan
 */
public class AuthenticationTokenFilterTest {

  private TokenDispatcher tokenDispatcher;

  private PermissionService permissionService;

  private AuthenticationTokenFilter filter;

  @BeforeEach
  void setUp() {
    tokenDispatcher = mock(TokenDispatcher.class);
    permissionService = mock(PermissionService.class);
    filter = new AuthenticationTokenFilter(tokenDispatcher, permissionService);
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
  }

  @Test
  void anonymousNonWhiteListRequestShouldBeRejected() throws Exception {
    MockHttpServletResponse response = doFilter(null, "/v1/devops/users");

    assertEquals(403, response.getStatus());
    assertTrue(response.getContentAsString().contains("Auth.000001"));
  }

  @Test
  void anonymousWhiteListRequestShouldPass() throws Exception {
    when(permissionService.isInWhiteList("/")).thenReturn(true);

    MockHttpServletResponse response = doFilter(null, "/");

    assertEquals(200, response.getStatus());
  }

  @Test
  void localWebSessionWithResetRequiredShouldBeBlocked() throws Exception {
    UserSession session = session(TokenType.WEB_SESSION, LoginType.LOCAL, 1);

    MockHttpServletResponse response = doFilter(session, "/v1/devops/users");

    assertEquals(403, response.getStatus());
    assertTrue(response.getContentAsString().contains("Auth.000009"));
  }

  @Test
  void localWebSessionWithResetRequiredShouldAccessPasswordApi() throws Exception {
    UserSession session = session(TokenType.WEB_SESSION, LoginType.LOCAL, 1);

    MockHttpServletResponse response = doFilter(session, "/v1/devops/users/u1/password");

    assertEquals(200, response.getStatus());
  }

  @Test
  void ssoWebSessionWithResetRequiredShouldNotBeBlocked() throws Exception {
    UserSession session = session(TokenType.WEB_SESSION, LoginType.OIDC, 1);

    MockHttpServletResponse response = doFilter(session, "/v1/devops/users");

    assertEquals(200, response.getStatus(),
        "SSO 会话不知道本地密码，强制改密会造成死锁");
  }

  @Test
  void apiTokenWithResetRequiredShouldNotBeBlockedHere() throws Exception {
    UserSession session = session(TokenType.API_TOKEN, null, 1);

    MockHttpServletResponse response = doFilter(session, "/v1/devops/users");

    assertEquals(200, response.getStatus(),
        "API Token 不携带本地密码，强制改密拦截没有意义");
  }

  private MockHttpServletResponse doFilter(UserSession session, String uri) throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();
    if (session != null) {
      when(tokenDispatcher.resolve(any())).thenReturn(CallerContext.of(session));
    }
    filter.doFilter(request, response, chain);
    return response;
  }

  private static UserSession session(TokenType tokenType, LoginType loginType, int resetRequired) {
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    user.setStatus(1);
    user.setPasswordResetRequired(resetRequired);
    UserSession session = new UserSession(user);
    session.setTokenType(tokenType);
    session.setLoginType(loginType);
    return session;
  }
}
