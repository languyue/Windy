package com.zj.pipeline.git.hook;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang.StringUtils;

/**
 * Git Webhook 签名与令牌校验。
 *
 * <p>所有比较均使用常量时间比较，未配置密钥时一律拒绝，签名缺失或非法时一律拒绝；
 * 支持通过英文逗号配置多个密钥以完成密钥轮换。</p>
 *
 * @author guyuelan
 */
public final class WebhookSignatureVerifier {

    private static final String HMAC_SHA256 = "HmacSHA256";

    private static final String GITHUB_SHA256_PREFIX = "sha256=";

    private static final String HEADER_GITHUB_SHA256 = "X-Hub-Signature-256";

    private static final String HEADER_GITLAB_TOKEN = "X-Gitlab-Token";

    private static final String HEADER_WEBHOOK_ID = "webhook-id";

    private static final String HEADER_WEBHOOK_TIMESTAMP = "webhook-timestamp";

    private static final String HEADER_WEBHOOK_SIGNATURE = "webhook-signature";

    private static final String HEADER_GITEA_SIGNATURE = "X-Gitea-Signature";

    private static final String STANDARD_WEBHOOKS_PREFIX = "whsec_";

    private static final String STANDARD_SIGNATURE_VERSION = "v1";

    private static final long TIMESTAMP_TOLERANCE_SECONDS = 300L;

    private static final int MAX_SECRET_COUNT = 20;

    private WebhookSignatureVerifier() {
    }

    /**
     * GitHub：仅校验 HMAC-SHA256 签名（X-Hub-Signature-256）
     */
    public static boolean verifyGithub(String payload, HttpServletRequest request, String secretSetting) {
        if (Objects.isNull(request) || Objects.isNull(payload)) {
            return false;
        }
        List<String> secrets = splitSecrets(secretSetting);
        if (secrets.isEmpty()) {
            return false;
        }
        String signature = request.getHeader(HEADER_GITHUB_SHA256);
        if (StringUtils.isBlank(signature)) {
            return false;
        }
        return verifyPrefixedHex(payload, signature, GITHUB_SHA256_PREFIX, secrets);
    }

    /**
     * GitLab：优先校验新版标准 Webhooks 签名
     * （webhook-id/webhook-timestamp/webhook-signature），未携带 webhook-signature 时兼容旧版 X-Gitlab-Token
     */
    public static boolean verifyGitlab(String payload, HttpServletRequest request, String secretSetting) {
        if (Objects.isNull(request) || Objects.isNull(payload)) {
            return false;
        }
        List<String> secrets = splitSecrets(secretSetting);
        if (secrets.isEmpty()) {
            return false;
        }
        String signatureHeader = request.getHeader(HEADER_WEBHOOK_SIGNATURE);
        if (StringUtils.isNotBlank(signatureHeader)) {
            return verifyStandardWebhook(payload, request, secrets, signatureHeader);
        }
        String token = request.getHeader(HEADER_GITLAB_TOKEN);
        if (StringUtils.isBlank(token)) {
            return false;
        }
        for (String secret : secrets) {
            if (constantTimeEquals(secret, token)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Gitea：校验 X-Gitea-Signature（hex HMAC-SHA256）或 X-Hub-Signature-256，
     * 签名缺失时一律拒绝
     */
    public static boolean verifyGitea(String payload, HttpServletRequest request, String secretSetting) {
        if (Objects.isNull(request) || Objects.isNull(payload)) {
            return false;
        }
        List<String> secrets = splitSecrets(secretSetting);
        if (secrets.isEmpty()) {
            return false;
        }
        String giteaSignature = request.getHeader(HEADER_GITEA_SIGNATURE);
        if (StringUtils.isNotBlank(giteaSignature)) {
            String provided = giteaSignature.trim().toLowerCase(Locale.ROOT);
            for (String secret : secrets) {
                String computed = hmacHex(payload, secret.getBytes(StandardCharsets.UTF_8));
                if (constantTimeEquals(computed, provided)) {
                    return true;
                }
            }
            return false;
        }
        String hubSignature = request.getHeader(HEADER_GITHUB_SHA256);
        if (StringUtils.isNotBlank(hubSignature)) {
            return verifyPrefixedHex(payload, hubSignature, GITHUB_SHA256_PREFIX, secrets);
        }
        return false;
    }

    private static boolean verifyPrefixedHex(String payload, String signature, String prefix,
        List<String> secrets) {
        String trimmed = signature.trim().toLowerCase(Locale.ROOT);
        if (!trimmed.startsWith(prefix)) {
            return false;
        }
        String provided = trimmed.substring(prefix.length());
        for (String secret : secrets) {
            String computed = hmacHex(payload, secret.getBytes(StandardCharsets.UTF_8));
            if (constantTimeEquals(computed, provided)) {
                return true;
            }
        }
        return false;
    }

    private static boolean verifyStandardWebhook(String payload, HttpServletRequest request,
        List<String> secrets, String signatureHeader) {
        String webhookId = request.getHeader(HEADER_WEBHOOK_ID);
        String timestamp = request.getHeader(HEADER_WEBHOOK_TIMESTAMP);
        if (StringUtils.isBlank(webhookId) || StringUtils.isBlank(timestamp)) {
            return false;
        }
        long timestampSeconds;
        try {
            timestampSeconds = Long.parseLong(timestamp.trim());
        } catch (NumberFormatException e) {
            return false;
        }
        long nowSeconds = System.currentTimeMillis() / 1000L;
        if (Math.abs(nowSeconds - timestampSeconds) > TIMESTAMP_TOLERANCE_SECONDS) {
            return false;
        }
        String signedContent = webhookId + "." + timestamp + "." + payload;
        List<String> providedSignatures = parseStandardSignatures(signatureHeader);
        if (providedSignatures.isEmpty()) {
            return false;
        }
        for (String secret : secrets) {
            byte[] key = resolveStandardKey(secret);
            if (Objects.isNull(key)) {
                continue;
            }
            byte[] hash = hmac(signedContent.getBytes(StandardCharsets.UTF_8), key);
            if (Objects.isNull(hash)) {
                continue;
            }
            String computed = Base64.getEncoder().encodeToString(hash);
            for (String provided : providedSignatures) {
                if (constantTimeEquals(computed, provided)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * 解析 webhook-signature 头：空格分隔多个签名，每个签名格式为 v1,base64
     */
    private static List<String> parseStandardSignatures(String signatureHeader) {
        List<String> signatures = new ArrayList<>();
        if (StringUtils.isBlank(signatureHeader)) {
            return signatures;
        }
        String[] tokens = signatureHeader.trim().split("\\s+");
        for (String token : tokens) {
            String[] parts = token.split(",", 2);
            if (parts.length == 2 && STANDARD_SIGNATURE_VERSION.equals(parts[0])
                && StringUtils.isNotBlank(parts[1])) {
                signatures.add(parts[1].trim());
            }
        }
        return signatures;
    }

    private static byte[] resolveStandardKey(String secret) {
        try {
            if (secret.startsWith(STANDARD_WEBHOOKS_PREFIX)) {
                String encoded = secret.substring(STANDARD_WEBHOOKS_PREFIX.length());
                if (StringUtils.isBlank(encoded)) {
                    return null;
                }
                return Base64.getDecoder().decode(encoded);
            }
            return secret.getBytes(StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static List<String> splitSecrets(String secretSetting) {
        List<String> secrets = new ArrayList<>();
        if (StringUtils.isBlank(secretSetting)) {
            return secrets;
        }
        String[] parts = secretSetting.split(",");
        for (String part : parts) {
            String value = part == null ? "" : part.trim();
            if (!value.isEmpty() && !secrets.contains(value)) {
                secrets.add(value);
                if (secrets.size() >= MAX_SECRET_COUNT) {
                    break;
                }
            }
        }
        return secrets;
    }

    private static String hmacHex(String payload, byte[] keyBytes) {
        byte[] hash = hmac(payload.getBytes(StandardCharsets.UTF_8), keyBytes);
        if (Objects.isNull(hash)) {
            return null;
        }
        StringBuilder hex = new StringBuilder(hash.length * 2);
        for (byte b : hash) {
            hex.append(Character.forDigit((b >> 4) & 0xF, 16));
            hex.append(Character.forDigit(b & 0xF, 16));
        }
        return hex.toString();
    }

    private static byte[] hmac(byte[] content, byte[] keyBytes) {
        if (Objects.isNull(keyBytes) || keyBytes.length == 0) {
            return null;
        }
        try {
            Mac mac = Mac.getInstance(HMAC_SHA256);
            mac.init(new SecretKeySpec(keyBytes, HMAC_SHA256));
            return mac.doFinal(content);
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
