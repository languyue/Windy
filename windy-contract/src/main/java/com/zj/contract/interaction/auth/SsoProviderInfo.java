package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 登录页展示的 SSO 提供商信息，不包含任何密钥。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class SsoProviderInfo {

  /**
   * 提供商标识
   */
  private String providerId;

  /**
   * 提供商展示名称
   */
  private String providerName;

  /**
   * 认证方式
   */
  private LoginType type;
}
