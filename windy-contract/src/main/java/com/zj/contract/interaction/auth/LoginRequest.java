package com.zj.contract.interaction.auth;

import java.util.Map;
import lombok.Data;

/**
 * 登录请求，兼容原有仅传用户名密码的报文。
 *
 * @author guyuelan
 */
@Data
public class LoginRequest {

  /**
   * 认证方式，为空时按本地用户名密码处理
   */
  private LoginType loginType;

  /**
   * 用户名
   */
  private String userName;

  /**
   * 密码，仅本地、LDAP 等方式使用
   */
  private String password;

  /**
   * SSO 提供商标识，loginType 为 OIDC/CAS/LDAP 时使用
   */
  private String providerId;

  /**
   * 扩展认证参数，例如 CAS 的 ticket
   */
  private Map<String, String> params;

  /**
   * 是否记住登录，true 时会话有效期使用记住我时长（默认 30 天）
   */
  private Boolean rememberMe;
}
