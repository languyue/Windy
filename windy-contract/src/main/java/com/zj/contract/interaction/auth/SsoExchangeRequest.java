package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * SSO 回调后一次性 code 换取登录结果的请求。
 *
 * @author guyuelan
 */
@Data
public class SsoExchangeRequest {

  /**
   * 一次性授权码，60 秒内有效
   */
  private String code;
}
