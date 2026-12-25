package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.auth.config.SecurityProperties;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 敏感操作二次确认：需携带当前用户登录密码。
 *
 * @author guyuelan
 */
public class ReauthServiceTest {

  private IUserQueryRepository userRepository;

  private UserBO user;

  private ReauthService reauthService;

  @BeforeEach
  void setUp() {
    userRepository = mock(IUserQueryRepository.class);
    PasswordPolicyService passwordPolicyService = new PasswordPolicyService(
        mock(PasswordEncoder.class), mock(IUserPasswordHistoryRepository.class),
        new SecurityProperties());
    reauthService = new ReauthService(userRepository, passwordPolicyService);
    user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    user.setPassword("Strong@2026");
    when(userRepository.getUserByUserId("u1")).thenReturn(user);
    UserSession session = new UserSession(user);
    SecurityContextHolder.getContext().setAuthentication(
        new UsernamePasswordAuthenticationToken(session, null, session.getAuthorities()));
  }

  @AfterEach
  void tearDown() {
    SecurityContextHolder.clearContext();
    RequestContextHolder.resetRequestAttributes();
  }

  @Test
  void missingSessionShouldBeRejected() {
    SecurityContextHolder.clearContext();

    ApiException exception = assertThrows(ApiException.class, () -> reauthService.requireReauth());

    assertEquals(ErrorCode.USER_TOKEN_INVALID.getCode(), exception.getCode());
  }

  @Test
  void missingPasswordHeaderShouldBeRejected() {
    setRequest(null);

    ApiException exception = assertThrows(ApiException.class, () -> reauthService.requireReauth());

    assertEquals(ErrorCode.REAUTH_REQUIRED.getCode(), exception.getCode());
  }

  @Test
  void wrongPasswordShouldBeRejected() {
    setRequest("Wrong@2026");

    ApiException exception = assertThrows(ApiException.class, () -> reauthService.requireReauth());

    assertEquals(ErrorCode.REAUTH_PASSWORD_ERROR.getCode(), exception.getCode());
  }

  @Test
  void correctPasswordShouldPass() {
    setRequest("Strong@2026");

    assertDoesNotThrow(() -> reauthService.requireReauth());
  }

  @Test
  void userWithoutLocalPasswordShouldNotSupportReauth() {
    user.setPassword(null);
    setRequest("Strong@2026");

    ApiException exception = assertThrows(ApiException.class, () -> reauthService.requireReauth());

    assertEquals(ErrorCode.REAUTH_NOT_SUPPORTED.getCode(), exception.getCode());
  }

  private static void setRequest(String password) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    if (password != null) {
      request.addHeader(Constants.REAUTH_PASSWORD_HEADER, password);
    }
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }
}
