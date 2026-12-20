package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.config.SecurityProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 登录失败计数与账号锁定。
 *
 * @author guyuelan
 */
public class LoginAttemptServiceTest {

  private MemoryCacheClient cacheClient;

  private LoginAttemptService loginAttemptService;

  @BeforeEach
  void setUp() {
    cacheClient = new MemoryCacheClient(1000);
    loginAttemptService = new LoginAttemptService(cacheClient, new SecurityProperties());
  }

  @Test
  void fifthFailureShouldLockAccount() {
    for (int i = 0; i < 4; i++) {
      assertFalse(loginAttemptService.registerFailure("windy"));
    }
    assertFalse(loginAttemptService.isLocked("windy"));

    assertTrue(loginAttemptService.registerFailure("windy"), "第 5 次失败应触发锁定");
    assertTrue(loginAttemptService.isLocked("windy"));
    long remaining = loginAttemptService.getLockRemainingSeconds("windy");
    assertTrue(remaining > 0 && remaining <= 15 * 60);
  }

  @Test
  void adminUnlockShouldReleaseAccountAndClearFailureCount() {
    lock("windy");
    loginAttemptService.unlock("windy");

    assertFalse(loginAttemptService.isLocked("windy"));
    assertEquals(0L, loginAttemptService.getLockRemainingSeconds("windy"));
    assertFalse(loginAttemptService.registerFailure("windy"), "解锁后失败计数应从 1 重新开始");
  }

  @Test
  void resetAfterSuccessShouldClearFailureCount() {
    for (int i = 0; i < 4; i++) {
      loginAttemptService.registerFailure("windy");
    }
    loginAttemptService.reset("windy");

    assertFalse(loginAttemptService.registerFailure("windy"));
    assertFalse(loginAttemptService.isLocked("windy"));
  }

  @Test
  void expiredLockShouldBeReleasedAutomatically() {
    cacheClient.set("login:lock:windy", System.currentTimeMillis() - 1000, 60);

    assertFalse(loginAttemptService.isLocked("windy"));
    assertEquals(0L, loginAttemptService.getLockRemainingSeconds("windy"));
  }

  @Test
  void blankUserNameShouldBeIgnored() {
    assertFalse(loginAttemptService.isLocked(null));
    assertFalse(loginAttemptService.isLocked(" "));
    assertFalse(loginAttemptService.registerFailure(null));
    assertEquals(0L, loginAttemptService.getLockRemainingSeconds(" "));
    loginAttemptService.reset(null);
    loginAttemptService.unlock(" ");
  }

  private void lock(String userName) {
    for (int i = 0; i < 5; i++) {
      loginAttemptService.registerFailure(userName);
    }
    assertTrue(loginAttemptService.isLocked(userName));
  }
}
