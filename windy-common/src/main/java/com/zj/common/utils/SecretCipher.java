package com.zj.common.utils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 敏感配置（环境变量、访问令牌等）的对称加解密工具。
 *
 * <p>环境敏感变量需要加密落库并在 master 侧部署时解密注入，console 与 master 共享本工具，
 * 因此两侧必须使用同一份 WINDY_SECRET_KEY。密钥加载与 TOKEN_SECRET 统一走
 * {@link SecretKeySupport}：优先取环境变量或启动参数 WINDY_SECRET_KEY，其次取
 * WINDY_SECRET_KEY_FILE 指定的密钥文件；未配置时非生产环境自动生成并持久化到
 * ~/.windy/secret.key，生产环境（prod profile 或 windy.secret.require-external-key=true）
 * 必须外部注入，缺少密钥或长度不足直接拒绝启动。</p>
 *
 * @author guyuelan
 */
public final class SecretCipher {

  private static final String ALGORITHM = "AES";
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int IV_LENGTH = 12;
  private static final int TAG_LENGTH_BIT = 128;
  private static final SecureRandom RANDOM = new SecureRandom();

  private static final String KEY_NAME = "WINDY_SECRET_KEY";
  private static final String DEFAULT_SECRET_FILE_NAME = "secret.key";
  private static final String REQUIRE_EXTERNAL_PROPERTY = "windy.secret.require-external-key";
  private static final String REQUIRE_EXTERNAL_ENV = "WINDY_SECRET_REQUIRE_EXTERNAL";
  private static final String SPRING_PROFILES_PROPERTY = "spring.profiles.active";
  private static final String SPRING_PROFILES_ENV = "SPRING_PROFILES_ACTIVE";

  private static volatile byte[] keyCache;

  private static volatile String keyFingerprint;

  private static volatile Boolean requireExternalOverride;

  private static volatile String activeProfilesOverride;

  private SecretCipher() {
  }

  /**
   * 启动时加载并校验密钥，日志输出密钥指纹；生产环境缺少密钥时快速失败。
   * console 与 master 在启动初始化组件中调用该方法，保证启动即校验。
   */
  public static void initialize(boolean requireExternalKey, String activeProfiles) {
    requireExternalOverride = requireExternalKey;
    activeProfilesOverride = activeProfiles;
    key();
  }

  /**
   * 当前密钥指纹（SHA-256 前 8 位），用于日志核对 console 与 master 是否一致
   */
  public static String getKeyFingerprint() {
    key();
    return keyFingerprint;
  }

  /**
   * 加密明文，输出 Base64(IV + 密文)
   */
  public static String encrypt(String plainText) {
    if (plainText == null) {
      return null;
    }
    byte[] key = key();
    try {
      byte[] iv = new byte[IV_LENGTH];
      RANDOM.nextBytes(iv);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, ALGORITHM),
          new GCMParameterSpec(TAG_LENGTH_BIT, iv));
      byte[] encrypted = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
      byte[] payload = new byte[iv.length + encrypted.length];
      System.arraycopy(iv, 0, payload, 0, iv.length);
      System.arraycopy(encrypted, 0, payload, iv.length, encrypted.length);
      return Base64.getEncoder().encodeToString(payload);
    } catch (Exception e) {
      throw new IllegalStateException("敏感信息加密失败", e);
    }
  }

  /**
   * 解密密文；非法密文（非加密的明文）原样返回，避免部署因历史数据中断。
   */
  public static String decrypt(String cipherText) {
    if (cipherText == null || cipherText.isEmpty()) {
      return cipherText;
    }
    byte[] key = key();
    try {
      byte[] payload = Base64.getDecoder().decode(cipherText);
      if (payload.length <= IV_LENGTH) {
        return cipherText;
      }
      byte[] iv = new byte[IV_LENGTH];
      System.arraycopy(payload, 0, iv, 0, IV_LENGTH);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, ALGORITHM),
          new GCMParameterSpec(TAG_LENGTH_BIT, iv));
      byte[] plain = cipher.doFinal(payload, IV_LENGTH, payload.length - IV_LENGTH);
      return new String(plain, StandardCharsets.UTF_8);
    } catch (Exception e) {
      return cipherText;
    }
  }

  private static byte[] key() {
    byte[] current = keyCache;
    if (current != null) {
      return current;
    }
    synchronized (SecretCipher.class) {
      if (keyCache == null) {
        loadKey();
      }
      return keyCache;
    }
  }

  private static void loadKey() {
    String directSecret = SecretKeySupport.readPropertyOrEnv(KEY_NAME, KEY_NAME);
    String configuredFile = SecretKeySupport.readPropertyOrEnv(KEY_NAME + "_FILE",
        KEY_NAME + "_FILE");
    String defaultFile = SecretKeySupport.defaultSecretFilePath(DEFAULT_SECRET_FILE_NAME);
    SecretKeySupport.ResolvedSecret resolved = SecretKeySupport.resolve(KEY_NAME, directSecret,
        null, configuredFile, defaultFile, resolveEnforceExternal());
    byte[] derivedKey = deriveKey(resolved.getSecret());
    // 先写指纹再写 keyCache，保证读取 keyCache 的线程能看到配套指纹
    keyFingerprint = resolved.getFingerprint();
    keyCache = derivedKey;
  }

  private static boolean resolveEnforceExternal() {
    if (Boolean.TRUE.equals(requireExternalOverride)) {
      return true;
    }
    String requireFlag = SecretKeySupport.readPropertyOrEnv(REQUIRE_EXTERNAL_PROPERTY,
        REQUIRE_EXTERNAL_ENV);
    if ("true".equalsIgnoreCase(requireFlag)) {
      return true;
    }
    String activeProfiles = activeProfilesOverride != null ? activeProfilesOverride
        : SecretKeySupport.readPropertyOrEnv(SPRING_PROFILES_PROPERTY, SPRING_PROFILES_ENV);
    return SecretKeySupport.isProdProfile(activeProfiles);
  }

  /**
   * 密钥派生保持历史算法（SHA-256 摘要取前 16 字节），修改会导致已有密文无法解密
   */
  private static byte[] deriveKey(String secret) {
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(secret.getBytes(StandardCharsets.UTF_8));
      return Arrays.copyOf(digest, 16);
    } catch (Exception e) {
      throw new IllegalStateException("敏感信息密钥初始化失败", e);
    }
  }

  /**
   * 仅供单元测试清理静态缓存与启动覆盖配置
   */
  static void resetForTest() {
    synchronized (SecretCipher.class) {
      keyCache = null;
      keyFingerprint = null;
      requireExternalOverride = null;
      activeProfilesOverride = null;
    }
  }
}
