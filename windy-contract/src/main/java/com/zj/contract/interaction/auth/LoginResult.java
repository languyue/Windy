package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录结果，token 与 expireTime 字段保持与历史版本兼容。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginResult {

  /**
   * 访问凭证，请求时放入 Authorization: Bearer <token>
   */
  private String token;

  /**
   * token 过期时间，单位秒
   */
  private Integer expireTime;

  /**
   * 凭证类型
   */
  private TokenType tokenType;

  /**
   * 是否需要先重置密码才能继续使用平台
   */
  private Boolean passwordResetRequired;

  /**
   * 刷新凭证，访问凭证过期后用于换取新凭证，只返回一次
   */
  private String refreshToken;

  /**
   * 刷新凭证过期时间戳（毫秒）
   */
  private Long refreshExpireTime;

  /**
   * 是否需要完成两步验证后才能完成登录
   */
  private Boolean mfaRequired;

  /**
   * 两步验证挑战凭证，仅在 mfaRequired=true 时返回
   */
  private String mfaToken;

  public LoginResult(String token, Integer expireTime, TokenType tokenType,
      Boolean passwordResetRequired) {
    this(token, expireTime, tokenType, passwordResetRequired, null, null, null, null);
  }
}
