package com.zj.master.config;

import com.zj.common.utils.SecretCipher;
import javax.annotation.PostConstruct;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 启动时加载并校验敏感配置加密密钥（WINDY_SECRET_KEY）。
 *
 * <p>master 侧部署时需解密 console 写入的敏感配置，因此两侧必须使用同一份密钥；
 * 生产环境缺少密钥或长度不足时直接拒绝启动，启动日志输出密钥指纹便于核对。</p>
 *
 * @author guyuelan
 */
@Component
public class SecretCipherInitializer {

  private final Environment environment;

  public SecretCipherInitializer(Environment environment) {
    this.environment = environment;
  }

  @PostConstruct
  public void initSecretCipher() {
    boolean requireExternalKey = environment.getProperty("windy.secret.require-external-key",
        Boolean.class, false);
    String activeProfiles = String.join(",", environment.getActiveProfiles());
    SecretCipher.initialize(requireExternalKey, activeProfiles);
  }
}
