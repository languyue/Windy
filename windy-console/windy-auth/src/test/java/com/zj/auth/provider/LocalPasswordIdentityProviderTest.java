package com.zj.auth.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.service.LoginAttemptService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IUserCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 本地密码认证，重点覆盖存量明文密码的一次性升级。
 *
 * @author guyuelan
 */
public class LocalPasswordIdentityProviderTest {

  private IUserQueryRepository userQueryRepository;

  private IUserCommandRepository userCommandRepository;

  private PasswordEncoder passwordEncoder;

  private LoginAttemptService loginAttemptService;

  private LocalPasswordIdentityProvider provider;

  @BeforeEach
  void setUp() {
    userQueryRepository = mock(IUserQueryRepository.class);
    userCommandRepository = mock(IUserCommandRepository.class);
    passwordEncoder = new BCryptPasswordEncoder();
    loginAttemptService = mock(LoginAttemptService.class);
    provider = new LocalPasswordIdentityProvider(userQueryRepository, userCommandRepository,
        passwordEncoder, loginAttemptService);
  }

  @Test
  void typeShouldBeLocal() {
    assertEquals(LoginType.LOCAL, provider.type());
  }

  @Test
  void legacyPlainPasswordShouldBeUpgradedOnFirstLogin() {
    UserBO user = user("admin", UserStatus.NORMAL.getType());
    when(userQueryRepository.getUserByUserName("windy")).thenReturn(user);

    UserBO authenticated = provider.authenticate(request("windy", "admin"));

    assertSame(user, authenticated);
    assertTrue(user.getPassword().startsWith("$2a$"), "明文密码首次登录后必须落库为 BCrypt");
    assertEquals(1, user.getPasswordResetRequired(), "升级后必须要求用户重置密码");
    assertNull(user.getSalt(), "BCrypt 不再使用 salt 列");
    verify(userCommandRepository).updateUser(user);
  }

  @Test
  void wrongPlainPasswordShouldBeRejectedWithoutUpgrade() {
    when(userQueryRepository.getUserByUserName("windy"))
        .thenReturn(user("admin", UserStatus.NORMAL.getType()));

    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("windy", "wrong")));

    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(), exception.getCode());
    verify(userCommandRepository, never()).updateUser(any());
  }

  @Test
  void bcryptPasswordShouldBeVerifiedWithoutUpgrade() {
    UserBO user = user(passwordEncoder.encode("admin"), UserStatus.NORMAL.getType());
    when(userQueryRepository.getUserByUserName("windy")).thenReturn(user);

    UserBO authenticated = provider.authenticate(request("windy", "admin"));

    assertSame(user, authenticated);
    verify(userCommandRepository, never()).updateUser(any());
  }

  @Test
  void wrongBcryptPasswordShouldBeRejected() {
    when(userQueryRepository.getUserByUserName("windy"))
        .thenReturn(user(passwordEncoder.encode("admin"), UserStatus.NORMAL.getType()));

    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("windy", "wrong")));

    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(), exception.getCode());
  }

  @Test
  void blankUsernameOrPasswordShouldBeRejected() {
    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(),
        assertThrows(ApiException.class, () -> provider.authenticate(request("", "admin")))
            .getCode());
    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(),
        assertThrows(ApiException.class, () -> provider.authenticate(request("windy", "")))
            .getCode());
  }

  @Test
  void unknownUserShouldBeRejected() {
    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("missing", "admin")));

    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(), exception.getCode());
  }

  @Test
  void disabledUserShouldBeBlocked() {
    when(userQueryRepository.getUserByUserName("windy"))
        .thenReturn(user("admin", UserStatus.DISABLE.getType()));

    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("windy", "admin")));

    assertEquals(ErrorCode.USER_WAS_BLOCKED.getCode(), exception.getCode());
  }

  @Test
  void lockedAccountShouldBeRejectedEvenWithCorrectPassword() {
    when(loginAttemptService.isLocked("windy")).thenReturn(true);
    when(userQueryRepository.getUserByUserName("windy"))
        .thenReturn(user(passwordEncoder.encode("admin"), UserStatus.NORMAL.getType()));

    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("windy", "admin")));

    assertEquals(ErrorCode.USER_ACCOUNT_LOCKED.getCode(), exception.getCode());
  }

  @Test
  void reachingFailureThresholdShouldLockAccount() {
    when(userQueryRepository.getUserByUserName("windy"))
        .thenReturn(user(passwordEncoder.encode("admin"), UserStatus.NORMAL.getType()));
    when(loginAttemptService.registerFailure("windy")).thenReturn(true);

    ApiException exception = assertThrows(ApiException.class,
        () -> provider.authenticate(request("windy", "wrong")));

    assertEquals(ErrorCode.USER_ACCOUNT_LOCKED.getCode(), exception.getCode());
  }

  private static LoginRequest request(String userName, String password) {
    LoginRequest request = new LoginRequest();
    request.setLoginType(LoginType.LOCAL);
    request.setUserName(userName);
    request.setPassword(password);
    return request;
  }

  private static UserBO user(String password, Integer status) {
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    user.setPassword(password);
    user.setSalt("legacy-salt");
    user.setStatus(status);
    return user;
  }
}
