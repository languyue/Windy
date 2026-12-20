package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录页可选项视图，用于控制本地账号密码登录是否开放。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class LoginOptionsView {

  /**
   * 是否允许本地账号密码登录，关闭时仅允许 SSO 登录
   */
  private Boolean localLoginEnabled;
}
