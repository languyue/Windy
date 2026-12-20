package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 两步验证登录请求。
 *
 * @author guyuelan
 */
@Data
public class MfaLoginRequest {

  /**
   * 密码校验通过后返回的挑战凭证
   */
  private String mfaToken;

  /**
   * 认证器生成的 6 位验证码
   */
  private String code;
}
