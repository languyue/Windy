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
   * 密码，仅本地账号密码登录使用
   */
  private String password;

  /**
   * SSO 提供商标识，loginType 为 CAS 时使用
   */
  private String providerId;

  /**
   * 扩展认证参数，例如 CAS 的 ticket
   */
  private Map<String, String> params;
}
