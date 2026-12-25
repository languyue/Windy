package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.ApiTokenView;
import com.zj.contract.interaction.auth.CreateApiTokenRequest;
import com.zj.contract.interaction.auth.CreateApiTokenResult;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * API Token 的签发、scope 校验与吊销。
 *
 * @author guyuelan
 */
public class ApiTokenServiceTest {

  private static final long MILLIS_PER_DAY = 24 * 60 * 60 * 1000L;

  private IApiTokenCommandRepository tokenRepository;

  private PermissionService permissionService;

  private ApiTokenService apiTokenService;

  @BeforeEach
  void setUp() {
    tokenRepository = mock(IApiTokenCommandRepository.class);
    IUserQueryRepository userQueryRepository = mock(IUserQueryRepository.class);
    permissionService = mock(PermissionService.class);
    IAuthService authService = mock(IAuthService.class);

    when(authService.getCurrentUserId()).thenReturn("u1");
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setGroupId("g1");
    when(userQueryRepository.getUserByUserId("u1")).thenReturn(user);
    when(tokenRepository.createToken(any())).thenReturn(true);
    when(tokenRepository.updateToken(any())).thenReturn(true);

    apiTokenService = new ApiTokenService(tokenRepository, userQueryRepository, permissionService,
        authService);
  }

  @Test
  void createTokenShouldStoreOnlyHashAndDefaultScope() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setTokenName("ci");

    CreateApiTokenResult result = apiTokenService.createToken(request);

    assertTrue(result.getToken().startsWith("wdy_"), "API Token 明文必须以 wdy_ 开头");
    assertEquals(68, result.getToken().length(), "32 字节随机数的十六进制长度");
    ApiTokenBO stored = captureStoredToken();
    assertEquals(DigestUtils.sha256Hex(result.getToken()), stored.getTokenHash(),
        "数据库只能保存 SHA-256 摘要");
    assertEquals(1, stored.getScopeType());
    assertNull(stored.getScopeResources());
    assertEquals("u1", stored.getUserId());
    assertEquals("ci", stored.getTokenName());
    assertEquals(1, stored.getStatus());
    long expectedExpire = System.currentTimeMillis() + 90 * MILLIS_PER_DAY;
    assertTrue(Math.abs(expectedExpire - stored.getExpireTime()) < 60000,
        "未指定过期天数时默认 90 天");
  }

  @Test
  void createTokenShouldAcceptResourceInsideUserScope() {
    when(permissionService.getUserResources("u1", "g1"))
        .thenReturn(Arrays.asList(resource("r1"), resource("r2")));
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeType(2);
    request.setResourceIds(Collections.singletonList("r1"));
    request.setExpireDays(7);

    CreateApiTokenResult result = apiTokenService.createToken(request);

    ApiTokenBO stored = captureStoredToken();
    assertEquals(2, stored.getScopeType());
    assertEquals("r1", stored.getScopeResources());
    long expectedExpire = System.currentTimeMillis() + 7 * MILLIS_PER_DAY;
    assertTrue(Math.abs(expectedExpire - stored.getExpireTime()) < 60000);
    assertTrue(result.getExpireTime() > System.currentTimeMillis());
  }

  @Test
  void createTokenShouldRejectResourceOutsideUserScope() {
    when(permissionService.getUserResources("u1", "g1"))
        .thenReturn(Collections.singletonList(resource("r1")));
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeType(2);
    request.setResourceIds(Arrays.asList("r1", "r9"));

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.createToken(request));

    assertEquals(ErrorCode.USER_NOT_HAVE_PERMISSION.getCode(), exception.getCode(),
        "不允许创建超出用户权限的 token");
    verify(tokenRepository, never()).createToken(any());
  }

  @Test
  void createTokenShouldNormalizeAndPersistOperationScope() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeOperates(Arrays.asList(" get ", "POST", "GET"));

    apiTokenService.createToken(request);

    assertEquals("GET,POST", captureStoredToken().getScopeOperate(),
        "操作范围必须统一大写、去重后逗号分隔落库");
  }

  @Test
  void createTokenShouldRejectUnsupportedOperation() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeOperates(Collections.singletonList("TRACE"));

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.createToken(request));

    assertEquals(ErrorCode.API_TOKEN_OPERATE_INVALID.getCode(), exception.getCode());
    verify(tokenRepository, never()).createToken(any());
  }

  @Test
  void getTokensShouldExposeOperationScope() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setTokenName("ro");
    token.setScopeType(1);
    token.setScopeOperate("GET,HEAD");
    token.setStatus(1);
    when(tokenRepository.getTokensByUserId("u1")).thenReturn(Collections.singletonList(token));

    List<ApiTokenView> views = apiTokenService.getTokens();

    assertEquals(Arrays.asList("GET", "HEAD"), views.get(0).getScopeOperates());
  }

  @Test
  void getTokensShouldReturnEmptyOperatesWhenNotLimited() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setScopeType(1);
    token.setStatus(1);
    when(tokenRepository.getTokensByUserId("u1")).thenReturn(Collections.singletonList(token));

    assertTrue(apiTokenService.getTokens().get(0).getScopeOperates().isEmpty(),
        "未限制操作时返回空列表，前端展示为不限制");
  }

  @Test
  void createTokenShouldRejectEmptyResourcesWhenScoped() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeType(2);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.createToken(request));

    assertEquals(ErrorCode.PARAM_VALIDATE_ERROR.getCode(), exception.getCode());
  }

  @Test
  void createTokenShouldRejectInvalidExpireDays() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setExpireDays(0);
    assertEquals(ErrorCode.PARAM_VALIDATE_ERROR.getCode(),
        assertThrows(ApiException.class, () -> apiTokenService.createToken(request)).getCode());

    request.setExpireDays(366);
    assertEquals(ErrorCode.PARAM_VALIDATE_ERROR.getCode(),
        assertThrows(ApiException.class, () -> apiTokenService.createToken(request)).getCode());
  }

  @Test
  void createTokenShouldRejectInvalidScopeType() {
    CreateApiTokenRequest request = new CreateApiTokenRequest();
    request.setScopeType(3);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.createToken(request));

    assertEquals(ErrorCode.PARAM_VALIDATE_ERROR.getCode(), exception.getCode());
  }

  @Test
  void revokeTokenShouldOnlyAllowOwner() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("other");
    token.setStatus(1);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.revokeToken("t1"));

    assertEquals(ErrorCode.USER_NOT_HAVE_PERMISSION.getCode(), exception.getCode());
    verify(tokenRepository, never()).updateToken(any());
  }

  @Test
  void revokeTokenShouldMarkStatusRevoked() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("u1");
    token.setStatus(1);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);

    assertTrue(apiTokenService.revokeToken("t1"));

    ArgumentCaptor<ApiTokenBO> captor = ArgumentCaptor.forClass(ApiTokenBO.class);
    verify(tokenRepository).updateToken(captor.capture());
    assertEquals(0, captor.getValue().getStatus());
  }

  @Test
  void revokeTokenShouldRejectUnknownToken() {
    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.revokeToken("missing"));

    assertEquals(ErrorCode.API_TOKEN_INVALID.getCode(), exception.getCode());
  }

  @Test
  void getTokensShouldMaskSecretAndParseScopedResources() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setTokenName("ci");
    token.setTokenHash("hash");
    token.setScopeType(2);
    token.setScopeResources("r1,r2");
    token.setStatus(1);
    when(tokenRepository.getTokensByUserId("u1")).thenReturn(Collections.singletonList(token));

    List<ApiTokenView> views = apiTokenService.getTokens();

    assertEquals(1, views.size());
    ApiTokenView view = views.get(0);
    assertEquals("t1", view.getTokenId());
    assertEquals(Arrays.asList("r1", "r2"), view.getResourceIds());
    assertFalse(view.getResourceIds().isEmpty());
  }

  @Test
  void deleteTokenShouldDeleteOwnTokenRecord() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("u1");
    token.setStatus(0);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);
    when(tokenRepository.deleteToken("t1")).thenReturn(true);

    assertTrue(apiTokenService.deleteToken("t1"));

    verify(tokenRepository).deleteToken("t1");
  }

  @Test
  void deleteTokenShouldRejectOthersToken() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("other");
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.deleteToken("t1"));

    assertEquals(ErrorCode.USER_NOT_HAVE_PERMISSION.getCode(), exception.getCode());
    verify(tokenRepository, never()).deleteToken(any());
  }

  @Test
  void deleteTokenShouldRejectUnknownToken() {
    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.deleteToken("missing"));

    assertEquals(ErrorCode.API_TOKEN_INVALID.getCode(), exception.getCode());
  }

  @Test
  void deleteTokenShouldRejectNormalStatusToken() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("u1");
    token.setStatus(1);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.deleteToken("t1"));

    assertEquals(ErrorCode.API_TOKEN_DELETE_REQUIRES_REVOKE.getCode(), exception.getCode());
    verify(tokenRepository, never()).deleteToken(any());
  }

  @Test
  void deleteTokenAsAdminShouldDeleteAnyTokenRecord() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("other");
    token.setStatus(0);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);
    when(tokenRepository.deleteToken("t1")).thenReturn(true);

    assertTrue(apiTokenService.deleteTokenAsAdmin("t1"));

    verify(tokenRepository).deleteToken("t1");
  }

  @Test
  void deleteTokenAsAdminShouldRejectNormalStatusToken() {
    ApiTokenBO token = new ApiTokenBO();
    token.setTokenId("t1");
    token.setUserId("other");
    token.setStatus(1);
    when(tokenRepository.getTokenByTokenId("t1")).thenReturn(token);

    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.deleteTokenAsAdmin("t1"));

    assertEquals(ErrorCode.API_TOKEN_DELETE_REQUIRES_REVOKE.getCode(), exception.getCode());
    verify(tokenRepository, never()).deleteToken(any());
  }

  @Test
  void deleteTokenAsAdminShouldRejectUnknownToken() {
    ApiException exception = assertThrows(ApiException.class,
        () -> apiTokenService.deleteTokenAsAdmin("missing"));

    assertEquals(ErrorCode.API_TOKEN_INVALID.getCode(), exception.getCode());
    verify(tokenRepository, never()).deleteToken(any());
  }

  private ApiTokenBO captureStoredToken() {
    ArgumentCaptor<ApiTokenBO> captor = ArgumentCaptor.forClass(ApiTokenBO.class);
    verify(tokenRepository).createToken(captor.capture());
    return captor.getValue();
  }

  private static ResourceBO resource(String resourceId) {
    ResourceBO resource = new ResourceBO();
    resource.setResourceId(resourceId);
    return resource;
  }
}
