package com.zj.auth.token;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * JWT 签名密钥加载与生产环境强制外部密钥的启动策略。
 *
 * @author guyuelan
 */
public class SecretProviderTest {

  private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";

  @TempDir
  Path tempDir;

  @Test
  void enforcedModeWithoutExternalSecretShouldFailFast() throws Exception {
    SecretProvider provider = provider(tempDir.resolve("token.secret"));
    setField(provider, "requireExternalSecret", true);

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        provider::initTokenSecret);

    assertTrue(exception.getMessage().contains("TOKEN_SECRET"));
  }

  @Test
  void prodProfileShouldEnforceExternalSecret() throws Exception {
    SecretProvider provider = provider(tempDir.resolve("token.secret"));
    setField(provider, "activeProfiles", "dev,prod");

    assertThrows(IllegalStateException.class, provider::initTokenSecret);
  }

  @Test
  void enforcedModeWithShortSecretShouldFailFast() throws Exception {
    SecretProvider provider = provider(tempDir.resolve("token.secret"));
    setField(provider, "requireExternalSecret", true);
    setField(provider, "envSecret", "short-secret");

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        provider::initTokenSecret);

    assertTrue(exception.getMessage().contains("长度不足"));
  }

  @Test
  void enforcedModeWithValidSecretShouldPass() throws Exception {
    SecretProvider provider = provider(tempDir.resolve("token.secret"));
    setField(provider, "activeProfiles", "prod");
    setField(provider, "envSecret", VALID_SECRET);

    assertDoesNotThrow(provider::initTokenSecret);
    assertEquals(VALID_SECRET, provider.getSecret());
  }

  @Test
  void nonProdShouldGenerateAndPersistSecretInFile() throws Exception {
    Path secretFile = tempDir.resolve("token.secret");
    SecretProvider provider = provider(secretFile);

    provider.initTokenSecret();

    String secret = provider.getSecret();
    assertTrue(secret.length() >= 32);
    assertTrue(Files.exists(secretFile));
    assertEquals(secret, new String(Files.readAllBytes(secretFile), StandardCharsets.UTF_8));

    SecretProvider second = provider(secretFile);
    second.initTokenSecret();
    assertEquals(secret, second.getSecret(), "重启后应从文件恢复同一密钥");
  }

  @Test
  void enforcedModeShouldLoadSecretFromSecretFile() throws Exception {
    Path secretFile = tempDir.resolve("token.secret");
    Files.write(secretFile, VALID_SECRET.getBytes(StandardCharsets.UTF_8));
    SecretProvider provider = provider(secretFile);
    setField(provider, "activeProfiles", "prod");

    assertDoesNotThrow(provider::initTokenSecret);
    assertEquals(VALID_SECRET, provider.getSecret());
  }

  @Test
  void legacySecretShouldBeUsedWhenPresent() throws Exception {
    SecretProvider provider = provider(tempDir.resolve("token.secret"));
    setField(provider, "legacySecret", VALID_SECRET);

    provider.initTokenSecret();

    assertEquals(VALID_SECRET, provider.getSecret());
  }

  private static SecretProvider provider(Path secretFile) throws Exception {
    SecretProvider provider = new SecretProvider();
    setField(provider, "secretFilePath", secretFile.toString());
    return provider;
  }

  private static void setField(SecretProvider provider, String name, Object value)
      throws Exception {
    Field field = SecretProvider.class.getDeclaredField(name);
    field.setAccessible(true);
    field.set(provider, value);
  }
}
