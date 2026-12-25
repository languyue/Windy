package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 忘记密码登记结果，不区分账号是否存在，避免账号枚举。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ForgotPasswordResult {

  /**
   * 是否已受理，始终为 true
   */
  private Boolean submitted;

  /**
   * 受理提示文案
   */
  private String message;
}
