package com.zj.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.zj.contract.interaction.auth.LoginType;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * SSO 认证通过后等待前端 exchange 换取的待完成登录信息。
 *
 * <p>SSO 回调阶段只完成身份认证并缓存最小必要信息，真正的会话创建放到一次性
 * exchange code 消费时执行，避免回调被预加载或前端未完成交换时提前产生可用会话。
 * 不缓存密码哈希等敏感字段。</p>
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PendingSsoLogin {

    private String userId;

    private String userName;

    private String nickName;

    private String groupId;

    private Integer status;

    private Integer passwordResetRequired;

    private LoginType loginType;

    private String providerId;

    private String loginIp;

    private String userAgent;

    private Boolean rememberMe;

    private Long createTime;
}
