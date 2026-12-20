package com.zj.contract.interaction.auth;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 两步验证绑定结果：密钥只在本次响应展示一次，确认验证码后才真正生效。
 *
 * @author guyuelan
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MfaSetupResult {

  /**
   * Base32 编码的 TOTP 密钥
   */
  private String secret;

  /**
   * 可导入认证器的 otpauth URI
   */
  private String otpauthUri;

  /**
   * 绑定有效期截止时间戳（毫秒）
   */
  private Long expireTime;
}
