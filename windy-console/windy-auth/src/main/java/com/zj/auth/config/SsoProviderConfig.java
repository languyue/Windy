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

    /* ==================== OIDC ==================== */

    /**
     * OIDC Issuer 地址，用于发现授权、token 与 JWKS 端点
     */
    private String issuerUri;

    private String clientId;

    private String clientSecret;

    /**
     * 回调地址，必须与 IdP 注册的一致
     */
    private String redirectUri;

    /**
     * 请求的 scope，默认 openid profile email
     */
    private String scopes = "openid profile email";

    /**
     * 用作用户名的 claim，默认 preferred_username
     */
    private String userNameClaim = "preferred_username";

    /**
     * 展示名称 claim
     */
    private String displayNameClaim = "name";

    /* ==================== CAS ==================== */

    /**
     * CAS 服务端地址，例如 https://cas.example.com/cas
     */
    private String casServerUrl;

    /**
     * 回调地址，必须与 CAS 注册的 service 一致
     */
    private String casServiceUrl;

    /* ==================== LDAP ==================== */

    /**
     * LDAP 地址，例如 ldap://ldap.example.com:389
     */
    private String ldapUrl;

    /**
     * 用户搜索 Base，例如 ou=people,dc=example,dc=com
     */
    private String userSearchBase;

    /**
     * 用户搜索过滤器，{0} 会替换为登录名，例如 (uid={0})
     */
    private String userSearchFilter = "(uid={0})";

    /**
     * 直接拼接用户 DN 的模板，配置后优先使用，例如 uid={0},ou=people,dc=example,dc=com
     */
    private String bindDnPattern;

    /**
     * 展示名称属性
     */
    private String displayNameAttribute = "cn";

    /**
     * 搜索用户时使用的管理账号 DN，可空
     */
    private String managerDn;

    /**
     * 搜索用户时使用的管理账号密码，可空
     */
    private String managerPassword;
}
