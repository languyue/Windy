package com.zj.auth.token;

import com.zj.auth.entity.UserSession;
import com.zj.contract.interaction.auth.TokenType;

/**
 * 单个凭证类型的校验器。
 *
 * @author guyuelan
 */
public interface TokenVerifier {

    /**
     * 支持的凭证类型
     */
    TokenType type();

    /**
     * 校验凭证，失败时返回 null 或抛出带错误码的业务异常
     */
    UserSession verify(String token);
}
