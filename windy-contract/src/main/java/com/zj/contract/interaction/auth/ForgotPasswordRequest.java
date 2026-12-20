package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 忘记密码登记请求。
 *
 * @author guyuelan
 */
@Data
public class ForgotPasswordRequest {

  private String userName;
}
