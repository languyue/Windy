package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * TOTP 验证码生成与校验（RFC 6238 向量、时间窗与重放拒绝）。
 *
 * @author guyuelan
 */
public class TotpServiceTest {

  /**
   * RFC 6238 SHA1 测试密钥 "12345678901234567890" 的 Base32 编码
   */
  private static final String RFC_SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";

  private final TotpService totpService = new TotpService();

  @Test
  void rfc6238VectorShouldMatch() {
    assertEquals("287082", totpService.generateCode(RFC_SECRET, 1L));
  }

  @Test
  void verifyCurrentStepCodeShouldReturnStep() {
    long currentStep = System.currentTimeMillis() / 1000L / 30L;
    String code = totpService.generateCode(RFC_SECRET, currentStep);

    Long verifiedStep = totpService.verifyCode(RFC_SECRET, code, null);

    assertNotNull(verifiedStep);
    assertTrue(Math.abs(verifiedStep - currentStep) <= 1);
  }

  @Test
  void verifyShouldRejectCodeOutsideTimeWindow() {
    long farStep = System.currentTimeMillis() / 1000L / 30L + 5;
    String code = totpService.generateCode(RFC_SECRET, farStep);

    assertNull(totpService.verifyCode(RFC_SECRET, code, null));
  }

  @Test
  void verifyShouldRejectReplayedStep() {
    long currentStep = System.currentTimeMillis() / 1000L / 30L;
    String code = totpService.generateCode(RFC_SECRET, currentStep);
    Long step = totpService.verifyCode(RFC_SECRET, code, null);
    assertNotNull(step);

    assertNull(totpService.verifyCode(RFC_SECRET, code, step), "同一时间步的验证码不得重复使用");
  }

  @Test
  void invalidInputShouldReturnNull() {
    assertNull(totpService.verifyCode(null, "123456", null));
    assertNull(totpService.verifyCode(RFC_SECRET, null, null));
    assertNull(totpService.verifyCode(RFC_SECRET, "12345", null));
    assertNull(totpService.verifyCode(RFC_SECRET, "abcdef", null));
    assertNull(totpService.verifyCode("not-base32!!", "123456", null));
  }

  @Test
  void generateSecretShouldBeBase32Encoded20Bytes() {
    String secret = totpService.generateSecret();

    assertNotNull(secret);
    byte[] decoded = TotpService.base32Decode(secret);
    assertNotNull(decoded);
    assertEquals(20, decoded.length);
  }

  @Test
  void otpauthUriShouldContainIssuerAndSecret() {
    String uri = totpService.buildOtpauthUri("windy user", "ABC");

    assertTrue(uri.startsWith("otpauth://totp/Windy:windy%20user?secret=ABC"));
    assertTrue(uri.contains("issuer=Windy"));
    assertTrue(uri.contains("digits=6"));
    assertTrue(uri.contains("period=30"));
  }
}
