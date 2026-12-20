package com.zj.auth.token;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import javax.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Web JWT 签名密钥的解析与持久化。
 *
 * <p>优先使用环境变量或启动参数 TOKEN_SECRET，其次兼容历史配置 windy.token.secret，
 * 都未配置时自动生成并持久化到用户目录，保证重启后密钥稳定。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class SecretProvider {

    /**
     * hs256签名要求的密钥长度，对应256bit
     */
    private static final int SECRET_BYTE_LENGTH = 32;

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String SECRET_FILE_NAME = "token.secret";

    /**
     * 优先通过环境变量或者启动参数-DTOKEN_SECRET配置
     */
    @Value("${TOKEN_SECRET:}")
    private String envSecret;

    /**
     * 历史配置方式，仅做兼容使用，不建议再把密钥明文保存在配置文件中
     */
    @Value("${windy.token.secret:}")
    private String legacySecret;

    /**
     * 未配置密钥时的持久化文件，默认在用户目录的.windy下
     */
    @Value("${TOKEN_SECRET_FILE:}")
    private String secretFilePath;

    /**
     * 是否强制要求外部注入密钥，生产 profile 下自动强制
     */
    @Value("${windy.token.require-external-secret:false}")
    private boolean requireExternalSecret;

    /**
     * 当前激活的 profile，包含 prod 时强制外部密钥
     */
    @Value("${spring.profiles.active:}")
    private String activeProfiles;

    private String tokenSecret;

    @PostConstruct
    public void initTokenSecret() {
        if (isExternalSecretEnforced()) {
            String externalSecret = resolveExternalSecret();
            if (StringUtils.isBlank(externalSecret)) {
                throw new IllegalStateException("TOKEN_SECRET 未配置：当前环境要求必须通过环境变量 "
                    + "TOKEN_SECRET 提供 JWT 签名密钥，拒绝启动");
            }
            if (externalSecret.length() < SECRET_BYTE_LENGTH) {
                throw new IllegalStateException("TOKEN_SECRET 长度不足：HS256 至少需要 "
                    + SECRET_BYTE_LENGTH + " 个字符，拒绝启动");
            }
            tokenSecret = externalSecret;
            log.info("token secret is loaded from external configuration in enforced mode");
            return;
        }
        tokenSecret = resolveSecret();
        if (tokenSecret.length() < SECRET_BYTE_LENGTH) {
            log.warn("token secret is too short, hs256 recommend at least {} characters", SECRET_BYTE_LENGTH);
        }
    }

    private boolean isExternalSecretEnforced() {
        if (requireExternalSecret) {
            return true;
        }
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

    private String resolveExternalSecret() {
        if (StringUtils.isNotBlank(envSecret)) {
            return envSecret.trim();
        }
        if (StringUtils.isNotBlank(legacySecret)) {
            log.warn("token secret is loaded from deprecated config windy.token.secret, "
                + "please use environment variable TOKEN_SECRET instead");
            return legacySecret.trim();
        }
        return null;
    }

    public String getSecret() {
        return tokenSecret;
    }

    private String resolveSecret() {
        if (StringUtils.isNotBlank(envSecret)) {
            log.info("token secret is loaded from environment variable TOKEN_SECRET");
            return envSecret.trim();
        }
        if (StringUtils.isNotBlank(legacySecret)) {
            log.warn("token secret is loaded from deprecated config windy.token.secret, "
                + "please use environment variable TOKEN_SECRET instead");
            return legacySecret.trim();
        }
        return loadOrCreateFileSecret();
    }

    private String loadOrCreateFileSecret() {
        Path secretPath = getSecretPath();
        if (Files.exists(secretPath)) {
            try {
                String existSecret = new String(Files.readAllBytes(secretPath), StandardCharsets.UTF_8).trim();
                if (StringUtils.isNotBlank(existSecret)) {
                    log.info("token secret is loaded from file {}", secretPath);
                    return existSecret;
                }
                log.warn("token secret file is empty, regenerate one, path={}", secretPath);
            } catch (IOException e) {
                log.error("read token secret file error, regenerate one, path={}", secretPath, e);
            }
        } else {
            log.info("token secret is not configured, generate a random one, path={}", secretPath);
        }
        return generateAndSaveSecret(secretPath);
    }

    private String generateAndSaveSecret(Path secretPath) {
        String secret = generateSecret();
        try {
            Files.createDirectories(secretPath.getParent());
            writeSecretFile(secretPath, secret);
            log.info("token secret is generated and saved to {}, keep it stable to avoid invalidating all tokens",
                secretPath);
        } catch (Exception e) {
            //写文件失败时不阻塞启动，仅使用内存密钥，重启后所有token失效
            log.error("save token secret file error, only the in-memory secret is used, path={}", secretPath, e);
            log.error("all tokens will be invalid after restart, please configure TOKEN_SECRET manually");
        }
        return secret;
    }

    private void writeSecretFile(Path secretPath, String secret) throws IOException {
        Files.write(secretPath, secret.getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE,
            StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        try {
            Files.setPosixFilePermissions(secretPath, PosixFilePermissions.fromString("rw-------"));
        } catch (Exception e) {
            log.info("can not set token secret file permission, maybe not a posix file system, path={}", secretPath);
        }
    }

    private Path getSecretPath() {
        if (StringUtils.isNotBlank(secretFilePath)) {
            return Paths.get(secretFilePath.trim());
        }
        return Paths.get(System.getProperty("user.home"), ".windy", SECRET_FILE_NAME);
    }

    private static String generateSecret() {
        byte[] secretBytes = new byte[SECRET_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(secretBytes);
        StringBuilder secretBuilder = new StringBuilder(secretBytes.length * 2);
        for (byte secretByte : secretBytes) {
            secretBuilder.append(Character.forDigit((secretByte >> 4) & 0xF, 16));
            secretBuilder.append(Character.forDigit(secretByte & 0xF, 16));
        }
        return secretBuilder.toString();
    }
}
