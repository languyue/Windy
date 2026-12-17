package com.zj.contract.interaction.auth;

/**
 * 登录认证方式类型。
 *
 * @author guyuelan
 */
public enum LoginType {

  /**
   * 本地用户名密码登录
   */
  LOCAL,

  /**
   * 标准 OIDC/OAuth2 单点登录
   */
  OIDC,

  /**
   * CAS 单点登录
   */
  CAS,

  /**
   * LDAP 目录认证
   */
  LDAP
}
