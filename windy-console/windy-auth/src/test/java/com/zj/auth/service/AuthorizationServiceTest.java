package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.entity.UserSession;
import com.zj.auth.permission.PermissionPointRegistry;
import com.zj.common.permission.PermissionPoint;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 鉴权入口的 scope 交集逻辑。
 *
 * @author guyuelan
 */
public class AuthorizationServiceTest {

  private PermissionService permissionService;

  private PermissionPointRegistry permissionPointRegistry;

  private AuthorizationService authorizationService;

  @BeforeEach
  void setUp() {
    permissionService = mock(PermissionService.class);
    permissionPointRegistry = mock(PermissionPointRegistry.class);
    authorizationService = new AuthorizationService(permissionService, permissionPointRegistry);
  }

  @Test
  void webSessionShouldUseAllUserResources() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Arrays.asList(resource("r1"), resource("r2"));
    when(permissionService.getUserResources(session)).thenReturn(resources);

    assertEquals(resources, authorizationService.getAuthorizedResources(session));
  }

  @Test
  void apiTokenShouldIntersectUserResourcesWithScope() {
    UserSession session = session(TokenType.API_TOKEN, Collections.singletonList("r1"));
    when(permissionService.getUserResources(session))
        .thenReturn(Arrays.asList(resource("r1"), resource("r2")));

    List<ResourceBO> authorized = authorizationService.getAuthorizedResources(session);

    assertEquals(1, authorized.size());
    assertEquals("r1", authorized.get(0).getResourceId());
  }

  @Test
  void apiTokenWithRevokedResourcesShouldHaveNothing() {
    UserSession session = session(TokenType.API_TOKEN, Collections.singletonList("r9"));
    when(permissionService.getUserResources(session))
        .thenReturn(Collections.singletonList(resource("r1")));

    assertTrue(authorizationService.getAuthorizedResources(session).isEmpty(),
        "token 指定资源已不在用户权限内时必须为空");
  }

  @Test
  void emptyScopeShouldHaveNothing() {
    UserSession session = session(TokenType.API_TOKEN, Collections.emptyList());
    when(permissionService.getUserResources(session))
        .thenReturn(Collections.singletonList(resource("r1")));

    assertTrue(authorizationService.getAuthorizedResources(session).isEmpty());
  }

  @Test
  void nullSessionShouldNotBeAuthorized() {
    assertFalse(authorizationService.isAuthorized("/v1/devops/users", "GET", null));
  }

  @Test
  void whiteListAndPersonalApiShouldPassDirectly() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    when(permissionService.isInWhiteList("/v1/devops/user/login")).thenReturn(true);
    when(permissionService.isPersonalApi("/v1/devops/user/detail")).thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/user/login", "POST", session));
    assertTrue(authorizationService.isAuthorized("/v1/devops/user/detail", "GET", session));
    verify(permissionService, never()).matchResources(any(), anyString(), anyString());
  }

  @Test
  void credentialManagementApisShouldOnlyAllowWebSession() {
    UserSession webSession = session(TokenType.WEB_SESSION, null);
    UserSession apiToken = session(TokenType.API_TOKEN, null);
    when(permissionService.isWebSessionOnlyApi("/v1/devops/users/u1/password")).thenReturn(true);
    when(permissionService.isWebSessionOnlyApi("/v1/devops/user/api-tokens")).thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users/u1/password", "PUT", webSession));
    assertTrue(authorizationService.isAuthorized("/v1/devops/user/api-tokens", "POST", webSession));
    assertFalse(authorizationService.isAuthorized("/v1/devops/users/u1/password", "PUT", apiToken),
        "API Token 不能修改密码");
    assertFalse(authorizationService.isAuthorized("/v1/devops/user/api-tokens", "POST", apiToken),
        "受限 API Token 不能创建或吊销 token 自我增殖");
  }

  @Test
  void apiTokenShouldStillAccessReadOnlyPersonalApi() {
    UserSession apiToken = session(TokenType.API_TOKEN, null);
    when(permissionService.isPersonalApi("/v1/devops/user/detail")).thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/user/detail", "GET", apiToken));
  }

  @Test
  void apiTokenOperationScopeShouldLimitHttpMethod() {
    UserSession session = session(TokenType.API_TOKEN, null);
    session.setScopeOperates(Collections.singletonList("GET"));
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionService.matchResources(eq(resources), eq("/v1/devops/users"), eq("GET")))
        .thenReturn(true);
    when(permissionService.matchResources(eq(resources), eq("/v1/devops/users"), eq("POST")))
        .thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users", "GET", session));
    assertFalse(authorizationService.isAuthorized("/v1/devops/users", "POST", session),
        "只读 Token 不允许写操作，即使资源本身允许");
  }

  @Test
  void apiTokenHeadShouldFallbackToGet() {
    UserSession session = session(TokenType.API_TOKEN, null);
    session.setScopeOperates(Collections.singletonList("GET"));
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionService.matchResources(eq(resources), eq("/v1/devops/users"), eq("HEAD")))
        .thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users", "HEAD", session),
        "HEAD 是 GET 的等价读取请求");
  }

  @Test
  void webSessionShouldIgnoreOperationScope() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    session.setScopeOperates(Collections.singletonList("GET"));
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionService.matchResources(eq(resources), eq("/v1/devops/users"), eq("POST")))
        .thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users", "POST", session),
        "操作粒度只约束 API Token，Web 会话不受影响");
  }

  @Test
  void noAuthorizedResourceShouldDeny() {
    UserSession session = session(TokenType.API_TOKEN, Collections.singletonList("r9"));
    when(permissionService.getUserResources(session))
        .thenReturn(Collections.singletonList(resource("r1")));

    assertFalse(authorizationService.isAuthorized("/v1/devops/users", "GET", session));
  }

  @Test
  void authorizationShouldDelegateToResourceMatcher() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionService.matchResources(eq(resources), eq("/v1/devops/users"), eq("GET")))
        .thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users", "GET", session));
  }

  @Test
  void isScopedShouldOnlyBeTrueForApiTokenWithScope() {
    assertTrue(authorizationService.isScoped(
        session(TokenType.API_TOKEN, Collections.singletonList("r1"))));
    assertFalse(authorizationService.isScoped(session(TokenType.API_TOKEN, null)));
    assertFalse(authorizationService.isScoped(
        session(TokenType.WEB_SESSION, Collections.singletonList("r1"))));
    assertFalse(authorizationService.isScoped(null));
  }

  @Test
  void permissionPointResourceShouldAuthorizeRequest() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionPointRegistry.resolve("/v1/devops/pipeline/p1", "POST"))
        .thenReturn(PermissionPoint.PIPELINE_EXECUTE);
    when(permissionService.matchPermission(resources, PermissionPoint.PIPELINE_EXECUTE))
        .thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/pipeline/p1", "POST", session));
    verify(permissionService, never()).matchResources(any(), anyString(), anyString());
  }

  @Test
  void permissionPointMissShouldFallbackToUrlResource() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionPointRegistry.resolve("/v1/devops/users", "GET"))
        .thenReturn(PermissionPoint.AUTH_READ);
    when(permissionService.matchPermission(resources, PermissionPoint.AUTH_READ)).thenReturn(false);
    when(permissionService.matchResources(resources, "/v1/devops/users", "GET")).thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/users", "GET", session),
        "权限点资源未命中时继续走 URL 匹配，兼容旧角色授权");
  }

  @Test
  void permissionPointAndUrlMissShouldDeny() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionPointRegistry.resolve("/v1/devops/users", "POST"))
        .thenReturn(PermissionPoint.AUTH_WRITE);
    when(permissionService.matchPermission(resources, PermissionPoint.AUTH_WRITE)).thenReturn(false);
    when(permissionService.matchResources(resources, "/v1/devops/users", "POST")).thenReturn(false);

    assertFalse(authorizationService.isAuthorized("/v1/devops/users", "POST", session));
  }

  @Test
  void unannotatedEndpointShouldKeepUrlMatching() {
    UserSession session = session(TokenType.WEB_SESSION, null);
    List<ResourceBO> resources = Collections.singletonList(resource("r1"));
    when(permissionService.getUserResources(session)).thenReturn(resources);
    when(permissionService.matchResources(resources, "/v1/devops/legacy", "GET")).thenReturn(true);

    assertTrue(authorizationService.isAuthorized("/v1/devops/legacy", "GET", session));
    verify(permissionService, never()).matchPermission(any(), any(PermissionPoint.class));
  }

  private static UserSession session(TokenType tokenType, List<String> scopeResources) {
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    UserSession session = new UserSession(user);
    session.setTokenType(tokenType);
    session.setScopeResources(scopeResources);
    return session;
  }

  private static ResourceBO resource(String resourceId) {
    ResourceBO resource = new ResourceBO();
    resource.setResourceId(resourceId);
    return resource;
  }
}
