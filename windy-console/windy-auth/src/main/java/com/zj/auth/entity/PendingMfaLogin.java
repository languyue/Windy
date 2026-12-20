package com.zj.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.zj.contract.interaction.auth.LoginType;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 本地密码校验通过、等待两步验证的一次性登录上下文，保存在缓存中。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class PendingMfaLogin {

    private String userId;

    private String userName;

    private Boolean rememberMe;

    private String loginIp;

    private String userAgent;

    private LoginType loginType;

    private String providerId;

    /**
     * 已尝试验证码错误次数，超过阈值后挑战作废
     */
    private Integer attempts;

    private Long createTime;
}
