package com.zj.pipeline.git.hook;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Git Webhook 签名与令牌校验。
 *
 * @author guyuelan
 */
public class WebhookSignatureVerifierTest {

  private static final String SECRET = "webhook-secret";

  private static final String PAYLOAD = "{\"ref\":\"refs/heads/main\"}";

  @Test
  void githubSha256SignatureShouldBeVerified() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Hub-Signature-256",
        "sha256=" + hmacHex("HmacSHA256", SECRET, PAYLOAD));

    assertTrue(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD + " ", request, SECRET),
        "篡改报文必须校验失败");
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, "other-secret"));
  }

  @Test
  void githubSha1SignatureShouldBeRejected() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Hub-Signature", "sha1=" + hmacHex("HmacSHA1", SECRET, PAYLOAD));

    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET),
        "已移除SHA1降级，仅接受HMAC-SHA256");
  }

  @Test
  void githubMissingOrInvalidSignatureShouldBeRejected() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET));

    request.addHeader("X-Hub-Signature-256", "md5=abc");
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET));

    MockHttpServletRequest valid = new MockHttpServletRequest();
    valid.addHeader("X-Hub-Signature-256",
        "sha256=" + hmacHex("HmacSHA256", SECRET, PAYLOAD));
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, valid, " "),
        "未配置密钥时必须拒绝");
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, valid, null));
    assertFalse(WebhookSignatureVerifier.verifyGithub(null, valid, SECRET));
  }

  @Test
  void githubSecretRotationShouldAcceptAnyConfiguredSecret() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Hub-Signature-256",
        "sha256=" + hmacHex("HmacSHA256", "new-secret", PAYLOAD));

    assertTrue(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, "old-secret, new-secret"));
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, "old-secret"));
  }

  @Test
  void gitlabStandardWebhookSignatureShouldBeVerified() {
    String key = "standard-webhook-key";
    String encodedKey = "whsec_" + Base64.getEncoder()
        .encodeToString(key.getBytes(StandardCharsets.UTF_8));
    String webhookId = "msg_123";
    String timestamp = String.valueOf(System.currentTimeMillis() / 1000L);
    String signature = hmacBase64(key, webhookId + "." + timestamp + "." + PAYLOAD);

    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("webhook-id", webhookId);
    request.addHeader("webhook-timestamp", timestamp);
    request.addHeader("webhook-signature", "v1,staleBase64 v1," + signature);

    assertTrue(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, encodedKey));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD + "x", request, encodedKey),
        "篡改报文必须校验失败");
    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, "other-secret"));
  }

  @Test
  void gitlabStandardWebhookShouldRejectExpiredTimestamp() {
    String key = "standard-webhook-key";
    String encodedKey = "whsec_" + Base64.getEncoder()
        .encodeToString(key.getBytes(StandardCharsets.UTF_8));
    String webhookId = "msg_124";
    String timestamp = String.valueOf(System.currentTimeMillis() / 1000L - 600L);
    String signature = hmacBase64(key, webhookId + "." + timestamp + "." + PAYLOAD);

    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("webhook-id", webhookId);
    request.addHeader("webhook-timestamp", timestamp);
    request.addHeader("webhook-signature", "v1," + signature);

    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, encodedKey),
        "超出时间窗口的签名必须拒绝");
  }

  @Test
  void gitlabStandardSignatureFailureMustNotFallbackToLegacyToken() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitlab-Token", SECRET);
    request.addHeader("webhook-id", "msg_125");
    request.addHeader("webhook-timestamp", String.valueOf(System.currentTimeMillis() / 1000L));
    request.addHeader("webhook-signature", "v1,invalid");

    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, SECRET),
        "携带标准签名头时必须按标准签名校验并fail closed");
  }

  @Test
  void gitlabLegacyTokenShouldBeVerifiedWhenNoStandardSignature() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitlab-Token", SECRET);

    assertTrue(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, "other-secret"));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, new MockHttpServletRequest(), SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(PAYLOAD, request, ""));
  }

  @Test
  void giteaSignatureShouldBeVerified() {
    MockHttpServletRequest signatureRequest = new MockHttpServletRequest();
    signatureRequest.addHeader("X-Gitea-Signature", hmacHex("HmacSHA256", SECRET, PAYLOAD));
    assertTrue(WebhookSignatureVerifier.verifyGitea(PAYLOAD, signatureRequest, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD + "x", signatureRequest, SECRET));
    assertTrue(WebhookSignatureVerifier.verifyGitea(PAYLOAD, signatureRequest,
        "old-secret," + SECRET), "密钥轮换时任一密钥命中即通过");

    MockHttpServletRequest hubRequest = new MockHttpServletRequest();
    hubRequest.addHeader("X-Hub-Signature-256",
        "sha256=" + hmacHex("HmacSHA256", SECRET, PAYLOAD));
    assertTrue(WebhookSignatureVerifier.verifyGitea(PAYLOAD, hubRequest, SECRET));
  }

  @Test
  void giteaEmptySignatureShouldBeRejected() {
    MockHttpServletRequest tokenOnly = new MockHttpServletRequest();
    tokenOnly.addHeader("X-Gitea-Token", SECRET);
    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD, tokenOnly, SECRET),
        "Gitea不再接受Token降级，必须携带签名");

    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD, new MockHttpServletRequest(), SECRET));
    MockHttpServletRequest valid = new MockHttpServletRequest();
    valid.addHeader("X-Gitea-Signature", hmacHex("HmacSHA256", SECRET, PAYLOAD));
    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD, valid, " "));
  }

  private static String hmacHex(String algorithm, String secret, String payload) {
    byte[] hash = hmac(algorithm, secret.getBytes(StandardCharsets.UTF_8), payload);
    StringBuilder hex = new StringBuilder(hash.length * 2);
    for (byte b : hash) {
      hex.append(Character.forDigit((b >> 4) & 0xF, 16));
      hex.append(Character.forDigit(b & 0xF, 16));
    }
    return hex.toString();
  }

  private static String hmacBase64(String secret, String payload) {
    byte[] hash = hmac("HmacSHA256", secret.getBytes(StandardCharsets.UTF_8), payload);
    return Base64.getEncoder().encodeToString(hash);
  }

  private static byte[] hmac(String algorithm, byte[] key, String payload) {
    try {
      Mac mac = Mac.getInstance(algorithm);
      mac.init(new SecretKeySpec(key, algorithm));
      return mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
