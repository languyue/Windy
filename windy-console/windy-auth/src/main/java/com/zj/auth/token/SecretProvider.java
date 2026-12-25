package com.zj.auth.token;

import com.zj.common.utils.SecretKeySupport;
import javax.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Web JWT 签名密钥的解析与持久化。
 *
 * <p>密钥解析统一委托 {@link SecretKeySupport}：优先使用环境变量或启动参数 TOKEN_SECRET，
 * 其次兼容历史配置 windy.token.secret，再次读取 TOKEN_SECRET_FILE 指定的密钥文件；
 * 都未配置时非生产环境自动生成并持久化到 ~/.windy/token.secret，生产环境强制外部注入。
 * 启动日志输出密钥指纹，便于核对多节点是否使用同一密钥。</p>
 *
 * @author guyuelan
 */
@Component
public class SecretProvider {

    private static final String KEY_NAME = "TOKEN_SECRET";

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
        SecretKeySupport.ResolvedSecret resolved = SecretKeySupport.resolve(KEY_NAME, envSecret,
            legacySecret, secretFilePath,
            SecretKeySupport.defaultSecretFilePath(SECRET_FILE_NAME), isExternalSecretEnforced());
        tokenSecret = resolved.getSecret();
    }

    private boolean isExternalSecretEnforced() {
        return requireExternalSecret || SecretKeySupport.isProdProfile(activeProfiles);
    }

    public String getSecret() {
        return tokenSecret;
    }
}
