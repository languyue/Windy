package com.zj.auth.provider;

import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.domain.entity.bo.auth.UserBO;

/**
 * 认证方式扩展点，每种登录方式实现一个 Provider。
 *
 * @author guyuelan
 */
public interface IdentityProvider {

    /**
     * 支持的认证方式
     */
    LoginType type();

    /**
     * 校验凭证并返回平台用户，失败时抛出带错误码的业务异常
     */
    UserBO authenticate(LoginRequest request);
}
