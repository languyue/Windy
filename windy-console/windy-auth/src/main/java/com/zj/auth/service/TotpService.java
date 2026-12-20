package com.zj.auth.service;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Objects;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * TOTP（RFC 6238）两步验证码的生成与校验。
 *
 * <p>使用 HMAC-SHA1、30 秒时间步长、6 位验证码，校验时允许前后各 1 个时间步的时钟偏移，
 * 并通过最近使用的时间步拒绝同一验证码的重复提交。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class TotpService {

    private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";

    private static final int SECRET_BYTES = 20;

    private static final int TIME_STEP_SECONDS = 30;

    private static final int DIGITS = 6;

    private static final int WINDOW = 1;

    private static final String HMAC_ALGORITHM = "HmacSHA1";

    private static final String ISSUER = "Windy";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    /**
     * 生成 20 字节随机密钥并以 Base32 编码返回
     */
    public String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        SECURE_RANDOM.nextBytes(bytes);
        return base32Encode(bytes);
    }

    /**
     * 校验验证码，命中时返回对应时间步，失败返回 null
     */
    public Long verifyCode(String secret, String code, Long lastUsedStep) {
        if (StringUtils.isBlank(secret) || StringUtils.isBlank(code)) {
            return null;
        }
        String normalized = code.trim();
        if (normalized.length() != DIGITS) {
            return null;
        }
        for (int i = 0; i < normalized.length(); i++) {
            if (!Character.isDigit(normalized.charAt(i))) {
                return null;
            }
        }
        byte[] key = base32Decode(secret);
        if (Objects.isNull(key) || key.length == 0) {
            return null;
        }
        long currentStep = System.currentTimeMillis() / 1000L / TIME_STEP_SECONDS;
        for (long offset = -WINDOW; offset <= WINDOW; offset++) {
            long step = currentStep + offset;
            if (step < 0) {
                continue;
            }
            if (Objects.nonNull(lastUsedStep) && step <= lastUsedStep) {
                continue;
            }
            if (constantTimeEquals(normalized, generateCode(key, step))) {
                return step;
            }
        }
        return null;
    }

    /**
     * 按指定时间步生成 6 位验证码，供校验与测试使用
     */
    public String generateCode(String secret, long timeStep) {
        byte[] key = base32Decode(secret);
        if (Objects.isNull(key) || key.length == 0) {
            return null;
        }
        return generateCode(key, timeStep);
    }

    /**
     * 生成 otpauth URI，可直接编码为二维码导入认证器
     */
    public String buildOtpauthUri(String userName, String secret) {
        String encodedUser;
        try {
            encodedUser = URLEncoder.encode(StringUtils.defaultString(userName), StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            encodedUser = StringUtils.defaultString(userName);
        }
        return "otpauth://totp/" + ISSUER + ":" + encodedUser + "?secret=" + secret
            + "&issuer=" + ISSUER + "&algorithm=SHA1&digits=" + DIGITS + "&period=" + TIME_STEP_SECONDS;
    }

    String generateCode(byte[] key, long timeStep) {
        try {
            byte[] stepBytes = ByteBuffer.allocate(8).putLong(timeStep).array();
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
            byte[] hash = mac.doFinal(stepBytes);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                | ((hash[offset + 1] & 0xFF) << 16)
                | ((hash[offset + 2] & 0xFF) << 8)
                | (hash[offset + 3] & 0xFF);
            int code = binary % 1000000;
            return String.format("%06d", code);
        } catch (Exception e) {
            log.error("generate totp code failed", e);
            return null;
        }
    }

    static String base32Encode(byte[] data) {
        StringBuilder builder = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte value : data) {
            buffer = (buffer << 8) | (value & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                builder.append(BASE32_ALPHABET.charAt((buffer >> (bitsLeft - 5)) & 0x1F));
                bitsLeft -= 5;
            }
        }
        if (bitsLeft > 0) {
            builder.append(BASE32_ALPHABET.charAt((buffer << (5 - bitsLeft)) & 0x1F));
        }
        return builder.toString();
    }

    static byte[] base32Decode(String value) {
        if (StringUtils.isBlank(value)) {
            return null;
        }
        String cleaned = value.trim().replace(" ", "").replace("=", "").toUpperCase();
        int buffer = 0;
        int bitsLeft = 0;
        byte[] output = new byte[cleaned.length() * 5 / 8];
        int index = 0;
        for (int i = 0; i < cleaned.length(); i++) {
            int decoded = BASE32_ALPHABET.indexOf(cleaned.charAt(i));
            if (decoded < 0) {
                return null;
            }
            buffer = (buffer << 5) | decoded;
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[index++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return output;
    }

    private boolean constantTimeEquals(String value, String otherValue) {
        if (Objects.isNull(value) || Objects.isNull(otherValue)) {
            return false;
        }
        return java.security.MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),
            otherValue.getBytes(StandardCharsets.UTF_8));
    }
}
