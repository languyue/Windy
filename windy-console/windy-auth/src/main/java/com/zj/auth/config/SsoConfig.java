package com.zj.auth.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * SSO 配置装配。
 *
 * @author guyuelan
 */
@Configuration
@EnableConfigurationProperties(SsoProperties.class)
public class SsoConfig {
}
