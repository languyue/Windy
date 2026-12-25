package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 管理员为用户绑定外部 SSO 身份的请求。
 *
 * @author guyuelan
 */
@Data
public class UserIdentityBindRequest {

  /**
   * SSO 提供商标识
   */
  private String providerId;

  /**
   * 外部身份唯一标识
   */
  private String externalId;

  /**
   * 外部身份展示名称
   */
  private String displayName;
}
