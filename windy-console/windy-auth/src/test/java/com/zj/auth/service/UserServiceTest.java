package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.entity.UpdatePassword;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.token.TokenService;
import com.zj.common.adapter.auth.IAuthService;
import com.zj.common.adapter.uuid.UniqueIdService;
import com.zj.common.exception.ApiException;
import com.zj.contract.auth.ResetPasswordResult;
import com.zj.contract.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserCommandRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 用户服务的凭证与状态变更安全行为。
 *
 * @author guyuelan
 */
public class UserServiceTest {

  private TokenService tokenService;

  private PasswordEncoder passwordEncoder;

  private IAuthService authService;

  private IUserCommandRepository userRepository;

  private UserService userService;

  @BeforeEach
  void setUp() {
    IdentityProviderRegistry identityProviderRegistry = mock(IdentityProviderRegistry.class);
    tokenService = mock(TokenService.class);
    passwordEncoder = mock(PasswordEncoder.class);
    authService = mock(IAuthService.class);
    userRepository = mock(IUserCommandRepository.class);
    UniqueIdService uniqueIdService = mock(UniqueIdService.class);
    userService = new UserService(identityProviderRegistry, tokenService, passwordEncoder,
        authService, userRepository, uniqueIdService);
  }

  @Test
  void resetPasswordShouldReturnRandomTemporaryPassword() {
    UserBO user = user("u1", "windy", "$2a$10$stored", 0);
    when(userRepository.getUserByUserId("u1")).thenReturn(user);
    when(passwordEncoder.encode(anyString())).thenReturn("$2a$10$temporary");

    ResetPasswordResult result = userService.resetPassword("u1");

    assertNotNull(result.getTemporaryPassword());
    assertEquals(16, result.getTemporaryPassword().length());
    assertNotEquals("windy123", result.getTemporaryPassword());
    assertEquals("$2a$10$temporary", user.getPassword());
    assertEquals(1, user.getPasswordResetRequired());
    verify(tokenService).revokeWebSession("u1");
  }

  @Test
  void disableUserShouldRevokeWebSession() {
    UserBO existing = user("u1", "windy", "$2a$10$stored", 0);
    existing.setGroupId("g1");
    when(userRepository.getUserByUserId("u1")).thenReturn(existing);
    when(userRepository.updateUser(any())).thenReturn(true);

    UserBO update = new UserBO();
    update.setStatus(0);
    update.setGroupId("g1");

    assertTrue(userService.updateUser("u1", update));
    verify(tokenService).revokeWebSession("u1");
  }

  @Test
  void updateNickNameOnlyShouldKeepSession() {
    UserBO existing = user("u1", "windy", "$2a$10$stored", 0);
    existing.setGroupId("g1");
    when(userRepository.getUserByUserId("u1")).thenReturn(existing);
    when(userRepository.updateUser(any())).thenReturn(true);

    UserBO update = new UserBO();
    update.setNickName("new name");
    update.setStatus(1);
    update.setGroupId("g1");

    assertTrue(userService.updateUser("u1", update));
    verify(tokenService, never()).revokeWebSession(anyString());
  }

  @Test
  void weakNewPasswordShouldBeRejected() {
    UserBO user = user("u1", "windy", "$2a$10$stored", 0);
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(userRepository.getUserByUserId("u1")).thenReturn(user);
    when(passwordEncoder.matches("old123", "$2a$10$stored")).thenReturn(true);

    UpdatePassword updatePassword = new UpdatePassword();
    updatePassword.setOldPassword("old123");
    updatePassword.setNewPassword("12345");

    ApiException exception = assertThrows(ApiException.class,
        () -> userService.updatePassword("u1", updatePassword));
    assertEquals(ErrorCode.USER_PASSWORD_ILLEGAL.getCode(), exception.getCode());
    verify(tokenService, never()).revokeWebSession(anyString());
  }

  @Test
  void passwordSameAsUserNameShouldBeRejected() {
    UserBO user = user("u1", "windy", "$2a$10$stored", 0);
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(userRepository.getUserByUserId("u1")).thenReturn(user);
    when(passwordEncoder.matches("old123", "$2a$10$stored")).thenReturn(true);

    UpdatePassword updatePassword = new UpdatePassword();
    updatePassword.setOldPassword("old123");
    updatePassword.setNewPassword("windy");

    ApiException exception = assertThrows(ApiException.class,
        () -> userService.updatePassword("u1", updatePassword));
    assertEquals(ErrorCode.USER_PASSWORD_ILLEGAL.getCode(), exception.getCode());
  }

  private static UserBO user(String userId, String userName, String password, int resetRequired) {
    UserBO user = new UserBO();
    user.setUserId(userId);
    user.setUserName(userName);
    user.setPassword(password);
    user.setStatus(1);
    user.setPasswordResetRequired(resetRequired);
    return user;
  }
}
