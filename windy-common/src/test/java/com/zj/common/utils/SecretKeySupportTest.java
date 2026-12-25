package com.zj.common.utils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 服务密钥解析测试：来源优先级、生产强制校验、自动生成持久化与指纹计算。
 *
 * @author guyuelan
 */
public class SecretKeySupportTest {

  private static final String VALID_SECRET = "0123456789abcdef0123456789abcdef";
  private static final String SECRET_NAME = "WINDY_SECRET_KEY";

  @TempDir
  Path tempDir;

  @Test
  void resolveShouldPreferDirectSecret() throws Exception {
    Path legacyFile = tempDir.resolve("legacy.key");
    Files.write(legacyFile, "legacy-secret-legacy-secret-legacy".getBytes(StandardCharsets.UTF_8));

    SecretKeySupport.ResolvedSecret resolved = SecretKeySupport.resolve(SECRET_NAME,
        "  " + VALID_SECRET + "  ", "legacy-secret-legacy-secret-legacy", legacyFile.toString(),
        tempDir.resolve("default.key").toString(), true);

    assertEquals(VALID_SECRET, resolved.getSecret());
    assertEquals(SecretKeySupport.Source.EXTERNAL, resolved.getSource());
    assertEquals(SECRET_NAME, resolved.getLocation());
    assertEquals(SecretKeySupport.fingerprint(VALID_SECRET), resolved.getFingerprint());
  }

  @Test
  void resolveShouldFallbackToLegacyThenFileThenDefaultFile() throws Exception {
    Path legacyFile = tempDir.resolve("legacy.key");
    Path defaultFile = tempDir.resolve("default.key");
    Files.write(legacyFile, "legacy-secret-legacy-secret-legacy".getBytes(StandardCharsets.UTF_8));
    Files.write(defaultFile, "default-secret-default-secret-defa".getBytes(StandardCharsets.UTF_8));

    SecretKeySupport.ResolvedSecret legacy = SecretKeySupport.resolve(SECRET_NAME, " ",
        " legacy-secret-legacy-secret-legacy ", legacyFile.toString(),
        defaultFile.toString(), true);
    assertEquals("legacy-secret-legacy-secret-legacy", legacy.getSecret());
    assertEquals(SecretKeySupport.Source.LEGACY, legacy.getSource());
    assertEquals("deprecated config", legacy.getLocation());

    SecretKeySupport.ResolvedSecret file = SecretKeySupport.resolve(SECRET_NAME, null, null,
        legacyFile.toString(), defaultFile.toString(), true);
    assertEquals("legacy-secret-legacy-secret-legacy", file.getSecret());
    assertEquals(SecretKeySupport.Source.FILE, file.getSource());
    assertEquals(legacyFile.toString(), file.getLocation());

    SecretKeySupport.ResolvedSecret defaultFromFile = SecretKeySupport.resolve(SECRET_NAME, null,
        null, "  ", defaultFile.toString(), true);
    assertEquals("default-secret-default-secret-defa", defaultFromFile.getSecret());
    assertEquals(SecretKeySupport.Source.FILE, defaultFromFile.getSource());
    assertEquals(defaultFile.toString(), defaultFromFile.getLocation());
  }

  @Test
  void resolveShouldFailFastWhenExternalEnforcedAndMissing() {
    Path file = tempDir.resolve("missing.key");

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        () -> SecretKeySupport.resolve(SECRET_NAME, null, null, file.toString(), file.toString(),
            true));

    assertTrue(exception.getMessage().contains(SECRET_NAME));
    assertTrue(exception.getMessage().contains("未配置"));
  }

  @Test
  void resolveShouldFailFastWhenExternalEnforcedAndTooShort() throws Exception {
    IllegalStateException fromDirect = assertThrows(IllegalStateException.class,
        () -> SecretKeySupport.resolve(SECRET_NAME, "short", null, null, null, true));
    assertTrue(fromDirect.getMessage().contains("长度不足"));

    Path shortFile = tempDir.resolve("short.key");
    Files.write(shortFile, "short".getBytes(StandardCharsets.UTF_8));
    IllegalStateException fromFile = assertThrows(IllegalStateException.class,
        () -> SecretKeySupport.resolve(SECRET_NAME, null, null, shortFile.toString(),
            shortFile.toString(), true));
    assertTrue(fromFile.getMessage().contains("长度不足"));
  }

  @Test
  void resolveShouldAllowShortSecretWhenNotEnforced() {
    SecretKeySupport.ResolvedSecret resolved = SecretKeySupport.resolve(SECRET_NAME, "short",
        null, null, tempDir.resolve("unused.key").toString(), false);

    assertEquals("short", resolved.getSecret());
    assertEquals(SecretKeySupport.Source.EXTERNAL, resolved.getSource());
  }

  @Test
  void resolveShouldGenerateAndPersistSecretFile() throws Exception {
    Path secretFile = tempDir.resolve("nested/generated.key");

    SecretKeySupport.ResolvedSecret generated = SecretKeySupport.resolve(SECRET_NAME, null, null,
        null, secretFile.toString(), false);

    assertEquals(SecretKeySupport.Source.GENERATED_FILE, generated.getSource());
    assertEquals(secretFile.toString(), generated.getLocation());
    assertEquals(64, generated.getSecret().length());
    assertTrue(Files.exists(secretFile));
    assertEquals(generated.getSecret(),
        new String(Files.readAllBytes(secretFile), StandardCharsets.UTF_8).trim());
    assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(secretFile)));

    SecretKeySupport.ResolvedSecret reloaded = SecretKeySupport.resolve(SECRET_NAME, null, null,
        secretFile.toString(), null, true);
    assertEquals(SecretKeySupport.Source.FILE, reloaded.getSource());
    assertEquals(generated.getSecret(), reloaded.getSecret());
  }

  @Test
  void resolveShouldFallbackToMemoryWhenSecretFileIsEmpty() throws Exception {
    Path emptyFile = tempDir.resolve("empty.key");
    Files.write(emptyFile, new byte[0]);

    SecretKeySupport.ResolvedSecret resolved = SecretKeySupport.resolve(SECRET_NAME, null, null,
        emptyFile.toString(), emptyFile.toString(), false);

    assertEquals(SecretKeySupport.Source.GENERATED_MEMORY, resolved.getSource());
    assertEquals(emptyFile.toString(), resolved.getLocation());
    assertEquals(64, resolved.getSecret().length());
    assertEquals(0L, Files.size(emptyFile));
  }

  @Test
  void readPropertyOrEnvShouldPreferSystemProperty() {
    String propertyName = "windy.test.secret.property";
    try {
      assertNull(SecretKeySupport.readPropertyOrEnv(propertyName, "WINDY_NOT_EXIST_ENV_KEY"));

      System.setProperty(propertyName, "  property-value  ");
      assertEquals("property-value",
          SecretKeySupport.readPropertyOrEnv(propertyName, "WINDY_NOT_EXIST_ENV_KEY"));
      assertEquals("property-value", SecretKeySupport.readPropertyOrEnv(propertyName, "PATH"));

      System.setProperty(propertyName, "   ");
      assertNotNull(SecretKeySupport.readPropertyOrEnv(propertyName, "PATH"));
    } finally {
      System.clearProperty(propertyName);
    }
  }

  @Test
  void isProdProfileShouldMatchAnyCommaSegmentIgnoringCase() {
    assertFalse(SecretKeySupport.isProdProfile(null));
    assertFalse(SecretKeySupport.isProdProfile("  "));
    assertFalse(SecretKeySupport.isProdProfile("dev"));
    assertFalse(SecretKeySupport.isProdProfile("dev,test"));
    assertFalse(SecretKeySupport.isProdProfile("production"));
    assertTrue(SecretKeySupport.isProdProfile("prod"));
    assertTrue(SecretKeySupport.isProdProfile("dev, PROD "));
    assertTrue(SecretKeySupport.isProdProfile("Prod,dev"));
  }

  @Test
  void defaultSecretFilePathShouldUseUserHome() {
    String expected = Paths.get(System.getProperty("user.home"), ".windy", "windy.key").toString();

    assertEquals(expected, SecretKeySupport.defaultSecretFilePath("windy.key"));
  }

  @Test
  void fingerprintShouldUseFirstFourBytesOfSha256() {
    assertEquals("", SecretKeySupport.fingerprint(null));
    assertEquals("ba7816bf", SecretKeySupport.fingerprint("abc"));
    assertEquals("ba7816bf", SecretKeySupport.fingerprint("abc"));
    assertFalse("ba7816bf".equals(SecretKeySupport.fingerprint("abd")));
  }

  @Test
  void generateSecretShouldReturnDistinctHexStrings() {
    String first = SecretKeySupport.generateSecret();
    String second = SecretKeySupport.generateSecret();

    assertEquals(64, first.length());
    assertEquals(64, second.length());
    assertFalse(first.equals(second));
    assertTrue(first.matches("[0-9a-f]{64}"));

    Set<String> secrets = new HashSet<>();
    for (int i = 0; i < 20; i++) {
      String secret = SecretKeySupport.generateSecret();
      assertTrue(secret.matches("[0-9a-f]{64}"));
      secrets.add(secret);
    }
    assertEquals(20, secrets.size());
  }
}
