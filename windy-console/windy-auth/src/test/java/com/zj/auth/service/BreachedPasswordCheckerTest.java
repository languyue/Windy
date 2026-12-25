package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.auth.config.SecurityProperties;
import org.junit.jupiter.api.Test;

/**
 * 泄露密码检测：内置离线字典比对。
 *
 * @author guyuelan
 */
public class BreachedPasswordCheckerTest {

  private final BreachedPasswordChecker checker =
      new BreachedPasswordChecker(new SecurityProperties());

  @Test
  void commonLeakedPasswordShouldBeDetected() {
    assertTrue(checker.isBreached("password123"));
    assertTrue(checker.isBreached("PASSWORD123"), "比对应忽略大小写");
    assertTrue(checker.isBreached("  Password123  "), "比对应忽略首尾空白");
    assertTrue(checker.isBreached("qwertyuiop"));
  }

  @Test
  void strongPasswordShouldNotBeDetected() {
    assertFalse(checker.isBreached("Strong@2026"));
    assertFalse(checker.isBreached("Wind@2026"));
    assertFalse(checker.isBreached("NewPass@2026"));
  }

  @Test
  void blankPasswordShouldNotBeDetected() {
    assertFalse(checker.isBreached(null));
    assertFalse(checker.isBreached(""));
    assertFalse(checker.isBreached("   "));
  }
}
