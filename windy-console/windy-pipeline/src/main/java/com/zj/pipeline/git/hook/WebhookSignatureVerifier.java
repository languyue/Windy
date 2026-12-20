package com.zj.pipeline.git.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang.StringUtils;

/**
 * Git Webhook 签名与令牌校验。
 *
 * <p>所有比较均使用常量时间比较，未配置密钥时一律拒绝，避免空密钥被伪造请求通过。</p>
 *
 * @author guyuelan
 */
public final class WebhookSignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private static final String HMAC_SHA1 = "HmacSHA1";

    private static final String GITHUB_SHA256_PREFIX = "sha256=";

    private static final String GITHUB_SHA1_PREFIX = "sha1=";

    private static final String HEADER_GITHUB_SHA256 = "X-Hub-Signature-256";

    private static final String HEADER_GITHUB_SHA1 = "X-Hub-Signature";

    private static final String HEADER_GITLAB_TOKEN = "X-Gitlab-Token";

    private static final String HEADER_GITEA_SIGNATURE = "X-Gitea-Signature";

    private static final String HEADER_GITEA_TOKEN = "X-Gitea-Token";

    private WebhookSignatureVerifier() {
    }

    /**
     * GitHub：优先校验 sha256 签名，兼容旧版 sha1 签名
     */
    public static boolean verifyGithub(String payload, HttpServletRequest request, String secret) {
        if (Objects.isNull(request) || StringUtils.isBlank(secret) || Objects.isNull(payload)) {
            return false;
        }
        String sha256Signature = request.getHeader(HEADER_GITHUB_SHA256);
        if (StringUtils.isNotBlank(sha256Signature)) {
            return verifyPrefixedSignature(payload, sha256Signature, GITHUB_SHA256_PREFIX, secret,
                HMAC_SHA256);
        }
        String sha1Signature = request.getHeader(HEADER_GITHUB_SHA1);
        return verifyPrefixedSignature(payload, sha1Signature, GITHUB_SHA1_PREFIX, secret,
            HMAC_SHA1);
    }

    /**
     * GitLab：校验 X-Gitlab-Token 头
     */
    public static boolean verifyGitlab(HttpServletRequest request, String secret) {
        if (Objects.isNull(request) || StringUtils.isBlank(secret)) {
            return false;
        }
        return constantTimeEquals(secret, request.getHeader(HEADER_GITLAB_TOKEN));
    }

    /**
     * Gitea：优先校验 HMAC-SHA256 签名，兼容 X-Gitea-Token
     */
    public static boolean verifyGitea(String payload, HttpServletRequest request, String secret) {
        if (Objects.isNull(request) || StringUtils.isBlank(secret) || Objects.isNull(payload)) {
            return false;
        }
        String signature = request.getHeader(HEADER_GITEA_SIGNATURE);
        if (StringUtils.isNotBlank(signature)) {
            String computed = hmacHex(payload, secret, HMAC_SHA256);
            return constantTimeEquals(computed, signature.trim().toLowerCase(Locale.ROOT));
        }
        return constantTimeEquals(secret, request.getHeader(HEADER_GITEA_TOKEN));
    }

    private static boolean verifyPrefixedSignature(String payload, String signature,
        String prefix, String secret, String algorithm) {
        if (StringUtils.isBlank(signature)) {
            return false;
        }
        String trimmed = signature.trim().toLowerCase(Locale.ROOT);
        if (!trimmed.startsWith(prefix)) {
            return false;
        }
        String provided = trimmed.substring(prefix.length());
        String computed = hmacHex(payload, secret, algorithm);
        return constantTimeEquals(computed, provided);
    }

    private static String hmacHex(String payload, String secret, String algorithm) {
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
            return null;
        }
    }

    private static boolean constantTimeEquals(String expected, String actual) {
        if (Objects.isNull(expected) || Objects.isNull(actual)) {
            return false;
        }
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
            actual.getBytes(StandardCharsets.UTF_8));
    }
}
