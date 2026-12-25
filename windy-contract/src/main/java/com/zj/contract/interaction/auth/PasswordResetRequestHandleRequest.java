package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 处理忘记密码找回申请的备注信息。
 *
 * @author guyuelan
 */
@Data
public class PasswordResetRequestHandleRequest {

  private String remark;
}
