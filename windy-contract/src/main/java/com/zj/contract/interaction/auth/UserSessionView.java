package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 用户登录会话视图，用于展示与撤销当前用户的多端登录会话。
 *
 * @author guyuelan
 */
@Data
public class UserSessionView {

  /**
   * 会话标识
   */
  private String sessionId;

  /**
   * 会话所属用户ID（管理员查看他人会话时返回）
   */
  private String userId;

  /**
   * 会话所属用户名（管理员查看他人会话时返回）
   */
  private String userName;

  /**
   * 登录IP
   */
  private String loginIp;

  /**
   * 登录客户端标识
   */
  private String userAgent;

  /**
   * 登录方式
   */
  private LoginType loginType;

  /**
   * 是否记住登录
   */
  private Boolean rememberMe;

  /**
   * 会话创建时间
   */
  private Long createTime;

  /**
   * 最近访问时间
   */
  private Long lastAccessTime;

  /**
   * 会话过期时间
   */
  private Long expireTime;

  /**
   * 空闲超时时间戳（毫秒），超过后会话失效
   */
  private Long idleExpireTime;

  /**
   * 是否为当前请求使用的会话
   */
  private Boolean current;
}
