package com.zj.common.utils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.SecureRandom;
import org.apache.commons.lang.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 服务密钥统一解析工具。
 *
 * <p>TOKEN_SECRET（JWT 签名）与 WINDY_SECRET_KEY（敏感配置加密）共用同一套密钥来源优先级、
 * 生产环境强制外部注入校验、本地自动生成持久化与指纹计算逻辑：</p>
 * <ol>
 *   <li>直接注入：环境变量或启动参数（-Dname=...）；</li>
 *   <li>历史配置兼容（可选）；</li>
 *   <li>密钥文件：显式配置的 name_FILE 路径，未配置时使用调用方提供的默认路径；</li>
 *   <li>非强制环境下自动生成 32 字节随机密钥并持久化到文件，保证重启后密钥稳定。</li>
 * </ol>
 *
 * <p>生产环境（enforceExternal=true）缺少密钥或长度不足时抛出 IllegalStateException，
 * 由调用方在启动阶段快速失败；任何日志都只输出密钥指纹，不输出密钥明文。</p>
 *
 * @author guyuelan
 */
public final class SecretKeySupport {

  /**
   * 密钥最小长度（HS256 对应 256bit）
   */
  public static final int MIN_SECRET_LENGTH = 32;

  private static final int GENERATED_BYTE_LENGTH = 32;

  private static final int FINGERPRINT_HEX_LENGTH = 8;

  private static final int FILE_READ_RETRY_TIMES = 5;

  private static final long FILE_READ_RETRY_INTERVAL_MS = 50L;

  private static final SecureRandom SECURE_RANDOM = new SecureRandom();

  private static final Logger log = LoggerFactory.getLogger(SecretKeySupport.class);

  private SecretKeySupport() {
  }

  /**
   * 密钥来源
   */
  public enum Source {
    EXTERNAL,
    LEGACY,
    FILE,
    GENERATED_FILE,
    GENERATED_MEMORY
  }

  /**
   * 解析结果：密钥本身、来源与指纹
   */
  public static final class ResolvedSecret {

    private final String secret;

    private final Source source;

    private final String location;

    ResolvedSecret(String secret, Source source, String location) {
      this.secret = secret;
      this.source = source;
      this.location = location;
    }

    public String getSecret() {
      return secret;
    }

    public Source getSource() {
      return source;
    }

    public String getLocation() {
      return location;
    }

    public String getFingerprint() {
      return SecretKeySupport.fingerprint(secret);
    }
  }

  /**
   * 按统一优先级解析密钥。
   *
   * @param name            密钥名称，同时作为环境变量/启动参数名与密钥文件环境变量名前缀（name_FILE）
   * @param directSecret    直接注入的密钥值（环境变量/启动参数/配置）
   * @param legacySecret    历史配置值，仅做兼容，可为空
   * @param configuredFile  显式配置的密钥文件路径，可为空
   * @param defaultFile     未显式配置时使用的默认密钥文件路径
   * @param enforceExternal 是否强制外部注入（生产环境）
   * @return 解析结果
   */
  public static ResolvedSecret resolve(String name, String directSecret, String legacySecret,
      String configuredFile, String defaultFile, boolean enforceExternal) {
    String direct = StringUtils.trimToNull(directSecret);
    if (direct != null) {
      validateLength(name, direct, enforceExternal);
      log.info("{} loaded from external configuration, fingerprint={}", name, fingerprint(direct));
      return new ResolvedSecret(direct, Source.EXTERNAL, name);
    }

    String legacy = StringUtils.trimToNull(legacySecret);
    if (legacy != null) {
      validateLength(name, legacy, enforceExternal);
      log.warn("{} loaded from deprecated config, please use environment variable {} or {}_FILE instead,"
          + " fingerprint={}", name, name, name, fingerprint(legacy));
      return new ResolvedSecret(legacy, Source.LEGACY, "deprecated config");
    }

    Path filePath = Paths.get(StringUtils.isBlank(configuredFile) ? defaultFile
        : configuredFile.trim());
    String fileSecret = readFromFile(filePath);
    if (fileSecret != null) {
      validateLength(name, fileSecret, enforceExternal);
      log.info("{} loaded from file {}, fingerprint={}", name, filePath, fingerprint(fileSecret));
      return new ResolvedSecret(fileSecret, Source.FILE, filePath.toString());
    }

    if (enforceExternal) {
      throw new IllegalStateException(name + " 未配置：当前环境要求必须通过环境变量 " + name
          + " 或 " + name + "_FILE（密钥文件 " + filePath + "）注入密钥，拒绝启动");
    }

    String generated = generateSecret();
    try {
      Path parent = filePath.toAbsolutePath().getParent();
      if (parent != null) {
        Files.createDirectories(parent);
      }
      Files.write(filePath, generated.getBytes(StandardCharsets.UTF_8),
          StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
      setOwnerOnlyPermission(filePath);
      log.info("{} is not configured, generated a random secret and saved to {}, fingerprint={},"
          + " keep the file stable so that encrypted data remains decryptable after restart",
          name, filePath, fingerprint(generated));
      return new ResolvedSecret(generated, Source.GENERATED_FILE, filePath.toString());
    } catch (FileAlreadyExistsException e) {
      String existing = readFromFile(filePath);
      if (existing != null) {
        validateLength(name, existing, enforceExternal);
        log.info("{} loaded from file {} created by another process, fingerprint={}", name, filePath,
            fingerprint(existing));
        return new ResolvedSecret(existing, Source.FILE, filePath.toString());
      }
      log.warn("secret file {} exists but is empty, cannot reuse or persist generated secret",
          filePath);
    } catch (IOException e) {
      log.error("save secret file {} error: {}", filePath, e.getMessage());
    }

    log.error("{} is not configured and failed to persist secret file {}, only in-memory secret is"
        + " used, fingerprint={}; after restart the secret will change", name, filePath,
        fingerprint(generated));
    return new ResolvedSecret(generated, Source.GENERATED_MEMORY, filePath.toString());
  }

  /**
   * 读取系统属性优先、环境变量兜底的配置值
   */
  public static String readPropertyOrEnv(String propertyName, String envName) {
    String propertyValue = StringUtils.trimToNull(System.getProperty(propertyName));
    if (propertyValue != null) {
      return propertyValue;
    }
    return StringUtils.trimToNull(System.getenv(envName));
  }

  /**
   * 判断 profile 列表是否包含 prod
   */
  public static boolean isProdProfile(String activeProfiles) {
    if (StringUtils.isBlank(activeProfiles)) {
      return false;
    }
    for (String profile : activeProfiles.split(",")) {
      if ("prod".equalsIgnoreCase(profile.trim())) {
        return true;
      }
    }
    return false;
  }

  /**
   * 用户目录下 .windy 目录中的默认密钥文件路径
   */
  public static String defaultSecretFilePath(String fileName) {
    return Paths.get(System.getProperty("user.home"), ".windy", fileName).toString();
  }

  /**
   * 密钥指纹：SHA-256 摘要前 8 位十六进制，用于日志核对多节点是否使用同一密钥
   */
  public static String fingerprint(String secret) {
    if (secret == null) {
      return "";
    }
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(secret.getBytes(StandardCharsets.UTF_8));
      StringBuilder builder = new StringBuilder(FINGERPRINT_HEX_LENGTH);
      for (int i = 0; i < FINGERPRINT_HEX_LENGTH / 2; i++) {
        int value = digest[i] & 0xFF;
        builder.append(Character.forDigit((value >> 4) & 0xF, 16));
        builder.append(Character.forDigit(value & 0xF, 16));
      }
      return builder.toString();
    } catch (Exception e) {
      throw new IllegalStateException("密钥指纹计算失败", e);
    }
  }

  /**
   * 生成 32 字节随机密钥（十六进制字符串，64 个字符）
   */
  public static String generateSecret() {
    byte[] secretBytes = new byte[GENERATED_BYTE_LENGTH];
    SECURE_RANDOM.nextBytes(secretBytes);
    StringBuilder builder = new StringBuilder(secretBytes.length * 2);
    for (byte secretByte : secretBytes) {
      builder.append(Character.forDigit((secretByte >> 4) & 0xF, 16));
      builder.append(Character.forDigit(secretByte & 0xF, 16));
    }
    return builder.toString();
  }

  private static void validateLength(String name, String secret, boolean enforceExternal) {
    if (enforceExternal && secret.length() < MIN_SECRET_LENGTH) {
      throw new IllegalStateException(name + " 长度不足：至少需要 " + MIN_SECRET_LENGTH
          + " 个字符，拒绝启动");
    }
    if (!enforceExternal && secret.length() < MIN_SECRET_LENGTH) {
      log.warn("{} is too short, recommend at least {} characters", name, MIN_SECRET_LENGTH);
    }
  }

  private static String readFromFile(Path filePath) {
    if (!Files.exists(filePath)) {
      return null;
    }
    for (int i = 0; i < FILE_READ_RETRY_TIMES; i++) {
      try {
        String content = new String(Files.readAllBytes(filePath), StandardCharsets.UTF_8).trim();
        if (!content.isEmpty()) {
          return content;
        }
      } catch (IOException e) {
        log.warn("read secret file {} error: {}", filePath, e.getMessage());
      }
      if (i < FILE_READ_RETRY_TIMES - 1) {
        sleepQuietly(FILE_READ_RETRY_INTERVAL_MS);
      }
    }
    log.warn("secret file {} is empty, treat as not configured", filePath);
    return null;
  }

  private static void setOwnerOnlyPermission(Path filePath) {
    try {
      Files.setPosixFilePermissions(filePath, PosixFilePermissions.fromString("rw-------"));
    } catch (Exception e) {
      log.info("can not set secret file permission, maybe not a posix file system, path={}",
          filePath);
    }
  }

  private static void sleepQuietly(long millis) {
    try {
      Thread.sleep(millis);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
  }
}
