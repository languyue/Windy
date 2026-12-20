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
 * <p>环境敏感变量需要加密落库并在 master 侧部署时解密注入，console 与 master 共享本工具。
 * 密钥优先取环境变量 WINDY_SECRET_KEY 的 SHA-256 摘要，未设置时使用内置默认密钥保证开箱可用。</p>
 *
 * @author guyuelan
 */
public final class SecretCipher {

  private static final String ALGORITHM = "AES";
  private static final String TRANSFORMATION = "AES/GCM/NoPadding";
  private static final int IV_LENGTH = 12;
  private static final int TAG_LENGTH_BIT = 128;
  private static final SecureRandom RANDOM = new SecureRandom();
  private static final byte[] KEY = deriveKey();

  private SecretCipher() {
  }

  /**
   * 加密明文，输出 Base64(IV + 密文)。
   */
  public static String encrypt(String plainText) {
    if (plainText == null) {
      return null;
    }
    try {
      byte[] iv = new byte[IV_LENGTH];
      RANDOM.nextBytes(iv);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(KEY, ALGORITHM),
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
    try {
      byte[] payload = Base64.getDecoder().decode(cipherText);
      if (payload.length <= IV_LENGTH) {
        return cipherText;
      }
      byte[] iv = new byte[IV_LENGTH];
      System.arraycopy(payload, 0, iv, 0, IV_LENGTH);
      Cipher cipher = Cipher.getInstance(TRANSFORMATION);
      cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(KEY, ALGORITHM),
          new GCMParameterSpec(TAG_LENGTH_BIT, iv));
      byte[] plain = cipher.doFinal(payload, IV_LENGTH, payload.length - IV_LENGTH);
      return new String(plain, StandardCharsets.UTF_8);
    } catch (Exception e) {
      return cipherText;
    }
  }

  private static byte[] deriveKey() {
    String secret = System.getenv("WINDY_SECRET_KEY");
    if (secret == null || secret.trim().isEmpty()) {
      secret = "windy-devops-secret-key-v1";
    }
    try {
      byte[] digest = MessageDigest.getInstance("SHA-256")
          .digest(secret.getBytes(StandardCharsets.UTF_8));
      return Arrays.copyOf(digest, 16);
    } catch (Exception e) {
      throw new IllegalStateException("敏感信息密钥初始化失败", e);
    }
  }
}
