package com.zj.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * SSO 登录流程中的一次性 state 数据，保存在缓存中并绑定浏览器 Cookie。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class SsoState {

    /**
     * SSO 提供商标识，防止 state 被串用到其他提供商回调
     */
    private String providerId;

    /**
     * OIDC nonce，用于绑定 id_token
     */
    private String nonce;

    /**
     * 与浏览器 Cookie 绑定的随机密钥，用于防御登录 CSRF
     */
    private String bindSecret;

    /**
     * 创建时间戳，毫秒
     */
    private Long createTime;
}
