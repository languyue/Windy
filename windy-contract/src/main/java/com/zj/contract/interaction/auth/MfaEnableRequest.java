package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 启用两步验证请求。
 *
 * @author guyuelan
 */
@Data
public class MfaEnableRequest {

  /**
   * 认证器生成的 6 位验证码
   */
  private String code;
}
