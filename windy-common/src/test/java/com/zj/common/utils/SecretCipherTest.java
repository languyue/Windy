package com.zj.common.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 敏感配置加解密与密钥加载策略测试。
 *
 * @author guyuelan
 */
public class SecretCipherTest {

  private static final String VALID_KEY = "0123456789abcdef0123456789abcdef";

  @TempDir
  Path tempDir;

  @BeforeEach
  void setUp() {
    clearProperties();
    SecretCipher.resetForTest();
  }

  @AfterEach
  void tearDown() {
    clearProperties();
    SecretCipher.resetForTest();
  }

  @Test
  void encryptAndDecryptShouldRoundTrip() {
    System.setProperty("WINDY_SECRET_KEY", VALID_KEY);

    String cipherText = SecretCipher.encrypt("secret-value");

    assertNotEquals("secret-value", cipherText);
    assertEquals("secret-value", SecretCipher.decrypt(cipherText));
    assertEquals(8, SecretCipher.getKeyFingerprint().length());
  }

  @Test
  void decryptNonCipherTextShouldReturnRawValue() {
    System.setProperty("WINDY_SECRET_KEY", VALID_KEY);

    assertEquals("plain-value", SecretCipher.decrypt("plain-value"));
  }

  @Test
  void prodProfileWithoutExternalKeyShouldFailFast() {
    System.setProperty("spring.profiles.active", "prod");
    System.setProperty("WINDY_SECRET_KEY_FILE", tempDir.resolve("secret.key").toString());

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        () -> SecretCipher.initialize(false, "prod"));

    assertTrue(exception.getMessage().contains("WINDY_SECRET_KEY"));
    assertTrue(exception.getMessage().contains("未配置"));
  }

  @Test
  void prodProfileWithShortKeyShouldFailFast() {
    System.setProperty("spring.profiles.active", "prod");
    System.setProperty("WINDY_SECRET_KEY", "short-key");

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        () -> SecretCipher.encrypt("value"));

    assertTrue(exception.getMessage().contains("长度不足"));
  }

  @Test
  void prodProfileShouldLoadKeyFromConfiguredFile() throws Exception {
    Path secretFile = tempDir.resolve("secret.key");
    Files.write(secretFile, VALID_KEY.getBytes(StandardCharsets.UTF_8));
    System.setProperty("WINDY_SECRET_KEY_FILE", secretFile.toString());

    SecretCipher.initialize(false, "prod");

    String cipherText = SecretCipher.encrypt("secret-value");
    assertEquals("secret-value", SecretCipher.decrypt(cipherText));
  }

  @Test
  void nonProdWithoutKeyShouldGenerateAndPersistToFile() throws Exception {
    Path secretFile = tempDir.resolve("secret.key");
    System.setProperty("WINDY_SECRET_KEY_FILE", secretFile.toString());

    String cipherText = SecretCipher.encrypt("secret-value");

    assertTrue(Files.exists(secretFile));
    String persisted = new String(Files.readAllBytes(secretFile), StandardCharsets.UTF_8).trim();
    assertEquals(64, persisted.length());

    SecretCipher.resetForTest();
    assertEquals("secret-value", SecretCipher.decrypt(cipherText), "重启后应从同一密钥文件恢复");
    assertEquals(persisted,
        new String(Files.readAllBytes(secretFile), StandardCharsets.UTF_8).trim());
  }

  private static void clearProperties() {
    System.clearProperty("WINDY_SECRET_KEY");
    System.clearProperty("WINDY_SECRET_KEY_FILE");
    System.clearProperty("spring.profiles.active");
    System.clearProperty("windy.secret.require-external-key");
  }
}
