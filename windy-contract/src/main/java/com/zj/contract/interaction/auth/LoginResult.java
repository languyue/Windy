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
}
