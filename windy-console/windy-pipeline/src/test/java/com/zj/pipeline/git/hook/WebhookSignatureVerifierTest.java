package com.zj.pipeline.git.hook;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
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
  void githubSha1SignatureShouldBeVerifiedAsFallback() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Hub-Signature", "sha1=" + hmacHex("HmacSHA1", SECRET, PAYLOAD));

    assertTrue(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, "other-secret"));
  }

  @Test
  void githubSha256HeaderShouldTakePrecedence() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Hub-Signature-256", "sha256=" + hmacHex("HmacSHA1", SECRET, PAYLOAD));
    request.addHeader("X-Hub-Signature", "sha1=" + hmacHex("HmacSHA1", SECRET, PAYLOAD));

    assertFalse(WebhookSignatureVerifier.verifyGithub(PAYLOAD, request, SECRET),
        "存在 sha256 头时必须按 sha256 校验");
  }

  @Test
  void githubRequestWithoutValidSignatureShouldBeRejected() {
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
  void gitlabTokenShouldBeVerified() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitlab-Token", SECRET);

    assertTrue(WebhookSignatureVerifier.verifyGitlab(request, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(request, "other-secret"));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(new MockHttpServletRequest(), SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitlab(request, ""));
  }

  @Test
  void giteaSignatureAndTokenShouldBeVerified() {
    MockHttpServletRequest signatureRequest = new MockHttpServletRequest();
    signatureRequest.addHeader("X-Gitea-Signature", hmacHex("HmacSHA256", SECRET, PAYLOAD));
    assertTrue(WebhookSignatureVerifier.verifyGitea(PAYLOAD, signatureRequest, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD + "x", signatureRequest, SECRET));

    MockHttpServletRequest tokenRequest = new MockHttpServletRequest();
    tokenRequest.addHeader("X-Gitea-Token", SECRET);
    assertTrue(WebhookSignatureVerifier.verifyGitea(PAYLOAD, tokenRequest, SECRET));
    assertFalse(WebhookSignatureVerifier.verifyGitea(PAYLOAD, tokenRequest, "other-secret"));
  }

  private static String hmacHex(String algorithm, String secret, String payload) {
    try {
      Mac mac = Mac.getInstance(algorithm);
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), algorithm));
      byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder(hash.length * 2);
      for (byte b : hash) {
        hex.append(Character.forDigit((b >> 4) & 0xF, 16));
        hex.append(Character.forDigit(b & 0xF, 16));
      }
      return hex.toString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
