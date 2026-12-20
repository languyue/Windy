package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.audit.AuditService;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.config.SecurityProperties;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.MfaDisableRequest;
import com.zj.contract.interaction.auth.MfaEnableRequest;
import com.zj.contract.interaction.auth.MfaSetupResult;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserCommandRepository;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * 两步验证的绑定、启用、停用与验证码校验。
 *
 * @author guyuelan
 */
public class MfaServiceTest {

  private IUserCommandRepository userRepository;

  private MemoryCacheClient cacheClient;

  private TotpService totpService;

  private IAuthService authService;

  private UserBO user;

  private MfaService mfaService;

  @BeforeEach
  void setUp() {
    userRepository = mock(IUserCommandRepository.class);
    cacheClient = new MemoryCacheClient(1000);
    totpService = new TotpService();
    authService = mock(IAuthService.class);
    AuditService auditService = mock(AuditService.class);
    PasswordPolicyService passwordPolicyService = new PasswordPolicyService(
        mock(PasswordEncoder.class), mock(IUserPasswordHistoryRepository.class),
        new SecurityProperties());
    user = user("u1", "windy");
    user.setPassword("Strong@2026");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(userRepository.getUserByUserId("u1")).thenReturn(user);
    mfaService = new MfaService(userRepository, cacheClient, totpService, passwordPolicyService,
        auditService, authService);
  }

  @Test
  void statusShouldReflectMfaEnabledFlag() {
    assertTrue(!mfaService.getStatus().getEnabled());
    user.setMfaEnabled(1);
    assertTrue(mfaService.getStatus().getEnabled());
  }

  @Test
  void setupShouldGenerateSecretAndCachePendingBinding() {
    MfaSetupResult result = mfaService.setup();

    assertNotNull(result.getSecret());
    assertTrue(result.getOtpauthUri().contains(result.getSecret()));
    assertTrue(result.getExpireTime() > System.currentTimeMillis());
    assertEquals(result.getSecret(),
        cacheClient.get("mfa:setup:u1", String.class));
  }

  @Test
  void setupShouldRejectWhenAlreadyEnabled() {
    user.setMfaEnabled(1);

    ApiException exception = assertThrows(ApiException.class, () -> mfaService.setup());

    assertEquals(ErrorCode.MFA_ALREADY_ENABLED.getCode(), exception.getCode());
  }

  @Test
  void enableShouldVerifyCodeAndPersistState() {
    MfaSetupResult setup = mfaService.setup();
    long step = System.currentTimeMillis() / 1000L / 30L;
    MfaEnableRequest request = new MfaEnableRequest();
    request.setCode(totpService.generateCode(setup.getSecret(), step));

    assertTrue(mfaService.enable(request));

    verify(userRepository).updateMfaState(org.mockito.ArgumentMatchers.eq("u1"),
        org.mockito.ArgumentMatchers.eq(1), org.mockito.ArgumentMatchers.eq(setup.getSecret()),
        any(Long.class));
    assertNull(cacheClient.get("mfa:setup:u1", String.class), "启用后应清理待绑定密钥");
  }

  @Test
  void enableWithWrongCodeShouldBeRejected() {
    mfaService.setup();
    MfaEnableRequest request = new MfaEnableRequest();
    request.setCode("000000x");

    ApiException exception = assertThrows(ApiException.class, () -> mfaService.enable(request));

    assertEquals(ErrorCode.MFA_CODE_INVALID.getCode(), exception.getCode());
    verify(userRepository, never()).updateMfaState(any(), any(), any(), any());
  }

  @Test
  void enableWithoutPendingSetupShouldBeRejected() {
    MfaEnableRequest request = new MfaEnableRequest();
    request.setCode("123456");

    ApiException exception = assertThrows(ApiException.class, () -> mfaService.enable(request));

    assertEquals(ErrorCode.MFA_SETUP_EXPIRED.getCode(), exception.getCode());
  }

  @Test
  void disableShouldRequirePasswordAndCode() {
    String secret = totpService.generateSecret();
    user.setMfaEnabled(1);
    user.setMfaSecret(secret);
    long step = System.currentTimeMillis() / 1000L / 30L;
    user.setMfaLastUsedStep(step - 5);

    MfaDisableRequest wrongPassword = new MfaDisableRequest();
    wrongPassword.setPassword("wrong");
    wrongPassword.setCode(totpService.generateCode(secret, step));
    ApiException passwordError = assertThrows(ApiException.class,
        () -> mfaService.disable(wrongPassword));
    assertEquals(ErrorCode.USER_PASSWORD_ERROR.getCode(), passwordError.getCode());

    MfaDisableRequest wrongCode = new MfaDisableRequest();
    wrongCode.setPassword("Strong@2026");
    wrongCode.setCode("000000x");
    ApiException codeError = assertThrows(ApiException.class, () -> mfaService.disable(wrongCode));
    assertEquals(ErrorCode.MFA_CODE_INVALID.getCode(), codeError.getCode());

    MfaDisableRequest request = new MfaDisableRequest();
    request.setPassword("Strong@2026");
    request.setCode(totpService.generateCode(secret, step));
    assertTrue(mfaService.disable(request));
    verify(userRepository).updateMfaState("u1", 0, null, null);
  }

  @Test
  void disableShouldRejectWhenNotEnabled() {
    MfaDisableRequest request = new MfaDisableRequest();
    request.setPassword("Strong@2026");

    ApiException exception = assertThrows(ApiException.class, () -> mfaService.disable(request));

    assertEquals(ErrorCode.MFA_NOT_ENABLED.getCode(), exception.getCode());
  }

  @Test
  void verifyCodeShouldReturnNullWhenMfaDisabledOrUserMissing() {
    assertNull(mfaService.verifyCode(user, "123456"));
    user.setMfaEnabled(1);
    user.setMfaSecret(totpService.generateSecret());
    assertNull(mfaService.verifyCode(null, "123456"));

    long step = System.currentTimeMillis() / 1000L / 30L;
    String code = totpService.generateCode(user.getMfaSecret(), step);
    assertEquals(step, mfaService.verifyCode(user, code));
  }

  private static UserBO user(String userId, String userName) {
    UserBO userBO = new UserBO();
    userBO.setUserId(userId);
    userBO.setUserName(userName);
    userBO.setStatus(1);
    userBO.setMfaEnabled(0);
    return userBO;
  }
}
