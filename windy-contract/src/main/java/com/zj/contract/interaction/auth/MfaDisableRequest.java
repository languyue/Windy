package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 停用两步验证请求，属于敏感操作需要同时校验登录密码与验证码。
 *
 * @author guyuelan
 */
@Data
public class MfaDisableRequest {

  private String password;

  private String code;
}
