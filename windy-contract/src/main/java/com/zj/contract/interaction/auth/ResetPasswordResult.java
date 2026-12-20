package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 重置密码结果。
 *
 * <p>临时密码只在本次响应中返回一次，管理员需线下告知用户，用户首次登录后强制修改。</p>
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ResetPasswordResult {

  private String temporaryPassword;

  /**
   * 临时密码过期时间戳（毫秒），为空表示不限期
   */
  private Long expireTime;

  public ResetPasswordResult(String temporaryPassword) {
    this(temporaryPassword, null);
  }
}
