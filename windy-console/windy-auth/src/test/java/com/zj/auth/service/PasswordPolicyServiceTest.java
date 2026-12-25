package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.config.SecurityProperties;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.auth.UserPasswordHistoryBO;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 密码复杂度、历史防复用与有效期策略。
 *
 * @author guyuelan
 */
public class PasswordPolicyServiceTest {

  private PasswordEncoder passwordEncoder;

  private IUserPasswordHistoryRepository passwordHistoryRepository;

  private SecurityProperties securityProperties;

  private PasswordPolicyService passwordPolicyService;

  @BeforeEach
  void setUp() {
    passwordEncoder = mock(PasswordEncoder.class);
    passwordHistoryRepository = mock(IUserPasswordHistoryRepository.class);
    securityProperties = new SecurityProperties();
    passwordPolicyService = new PasswordPolicyService(passwordEncoder, passwordHistoryRepository,
        securityProperties);
  }

  @Test
  void shortWeakOrSimplePasswordShouldBeRejected() {
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", "12345"));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", "12345678"));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", "abcdefgh"));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", "windy123"));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", repeat("Aa1@", 17)));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", ""));
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", null));
  }

  @Test
  void passwordContainingUserNameShouldBeRejected() {
    assertIllegal(() -> passwordPolicyService.validateStrength("windy", "Windy@2026"));
    assertDoesNotThrow(() -> passwordPolicyService.validateStrength("windy", "Wind@2026"));
  }

  @Test
  void strongPasswordShouldPass() {
    assertDoesNotThrow(() -> passwordPolicyService.validateStrength("windy", "Strong@2026"));
  }

  @Test
  void newPasswordShouldNotEqualCurrentPasswordOrReuseHistory() {
    UserBO user = user("u1", "windy", "$2a$10$current");
    when(passwordEncoder.matches("OldPass@2026", "$2a$10$current")).thenReturn(true);
    assertIllegal(() -> passwordPolicyService.validateNewPassword(user, "OldPass@2026"));

    UserPasswordHistoryBO history = new UserPasswordHistoryBO();
    history.setPasswordHash("$2a$10$history");
    when(passwordHistoryRepository.getRecentPasswords("u1", 5))
        .thenReturn(Collections.singletonList(history));
    when(passwordEncoder.matches("Paid@2026x", "$2a$10$history")).thenReturn(true);
    assertIllegal(() -> passwordPolicyService.validateNewPassword(user, "Paid@2026x"));

    assertDoesNotThrow(() -> passwordPolicyService.validateNewPassword(user, "NewPass@2026"));
  }

  @Test
  void recordPasswordShouldPersistAndTrim() {
    passwordPolicyService.recordPassword("u1", "$2a$10$encoded");

    verify(passwordHistoryRepository).createPasswordHistory(any(UserPasswordHistoryBO.class));
    verify(passwordHistoryRepository).trimPasswords("u1", 5);
  }

  @Test
  void recordPasswordShouldIgnoreBlankInput() {
    passwordPolicyService.recordPassword("u1", " ");
    passwordPolicyService.recordPassword(null, "$2a$10$encoded");

    verify(passwordHistoryRepository, never()).createPasswordHistory(any());
  }

  @Test
  void recordPasswordShouldSwallowRepositoryFailure() {
    when(passwordHistoryRepository.createPasswordHistory(any()))
        .thenThrow(new RuntimeException("db down"));

    assertDoesNotThrow(() -> passwordPolicyService.recordPassword("u1", "$2a$10$encoded"));
  }

  @Test
  void isPasswordExpiredShouldRespectConfiguredDays() {
    UserBO user = user("u1", "windy", "$2a$10$current");
    assertFalse(passwordPolicyService.isPasswordExpired(user), "未配置有效期时不应过期");

    securityProperties.getPassword().setExpireDays(30);
    user.setPasswordUpdateTime(System.currentTimeMillis());
    assertFalse(passwordPolicyService.isPasswordExpired(user));

    user.setPasswordUpdateTime(System.currentTimeMillis() - 31L * 24 * 60 * 60 * 1000);
    assertTrue(passwordPolicyService.isPasswordExpired(user));

    user.setPasswordUpdateTime(null);
    assertFalse(passwordPolicyService.isPasswordExpired(user));
    assertFalse(passwordPolicyService.isPasswordExpired(null));
  }

  @Test
  void passwordMatchesShouldSupportBcryptAndLegacyPlain() {
    when(passwordEncoder.matches("NewPass@2026", "$2a$10$hash")).thenReturn(true);

    assertTrue(passwordPolicyService.passwordMatches("NewPass@2026", "$2a$10$hash"));
    assertFalse(passwordPolicyService.passwordMatches("wrong", "$2a$10$hash"));
    assertTrue(passwordPolicyService.passwordMatches("legacy123", "legacy123"));
    assertFalse(passwordPolicyService.passwordMatches("", "$2a$10$hash"));
    assertFalse(passwordPolicyService.passwordMatches(null, "legacy123"));
  }

  private static void assertIllegal(Runnable action) {
    ApiException exception = assertThrows(ApiException.class, action::run);
    assertEquals(ErrorCode.USER_PASSWORD_ILLEGAL.getCode(), exception.getCode());
  }

  private static String repeat(String value, int times) {
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < times; i++) {
      builder.append(value);
    }
    return builder.toString();
  }

  private static UserBO user(String userId, String userName, String password) {
    UserBO user = new UserBO();
    user.setUserId(userId);
    user.setUserName(userName);
    user.setPassword(password);
    user.setStatus(1);
    return user;
  }
}
