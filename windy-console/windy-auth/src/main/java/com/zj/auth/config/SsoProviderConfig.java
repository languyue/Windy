package com.zj.auth.config;

import com.zj.contract.interaction.auth.LoginType;
import lombok.Data;

/**
 * 单个 SSO 提供商的配置。
 *
 * @author guyuelan
 */
@Data
public class SsoProviderConfig {

    /**
     * 提供商标识，登录接口中用于路由
     */
    private String providerId;

    /**
     * 登录页展示名称
     */
    private String providerName;

    /**
     * 认证方式
     */
    private LoginType type;

    /**
     * 是否启用
     */
    private boolean enabled = true;

    /**
     * 是否自动创建未绑定的平台用户
     */
    private boolean autoCreateUser = false;

    /**
     * 未开启自动创建时的绑定策略：AUTO_BY_USERNAME 按同名用户自动绑定，MANUAL 需管理员绑定
     */
    private String bindingMode = "MANUAL";

    /**
     * 连接认证中心的超时时间（毫秒）
     */
    private int connectTimeoutMs = 5000;

    /**
     * 读取认证中心响应的超时时间（毫秒）
     */
    private int readTimeoutMs = 10000;

    /**
     * 自动创建用户时的默认组织ID，为空时使用第一个组织
     */
    private String defaultGroupId;

    /* ==================== CAS ==================== */

    /**
     * CAS 服务端地址，例如 https://cas.example.com/cas
     */
    private String casServerUrl;

    /**
     * 回调地址，必须与 CAS 注册的 service 一致
     */
    private String casServiceUrl;
}
