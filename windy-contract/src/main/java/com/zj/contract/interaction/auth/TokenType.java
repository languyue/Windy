package com.zj.contract.interaction.auth;

/**
 * 访问凭证类型。
 *
 * @author guyuelan
 */
public enum TokenType {

  /**
   * 浏览器登录会话凭证，服务端保存会话状态
   */
  WEB_SESSION,

  /**
   * 供脚本或第三方系统调用的 API 凭证，无会话状态，可独立吊销
   */
  API_TOKEN
}
