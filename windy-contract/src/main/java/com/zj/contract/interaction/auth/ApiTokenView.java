package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * API Token 展示信息，不包含 token 明文。
 *
 * @author guyuelan
 */
@Data
public class ApiTokenView {

  /**
   * token 标识
   */
  private String tokenId;

  /**
   * token 名称
   */
  private String tokenName;

  /**
   * 归属用户ID
   */
  private String userId;

  /**
   * 归属用户名称，仅管理员视图填充
   */
  private String userName;

  /**
   * 授权范围类型：1 跟随用户全部权限，2 指定资源
   */
  private Integer scopeType;

  /**
   * 指定资源的 ID 列表
   */
  private java.util.List<String> resourceIds;

  /**
   * 允许的 HTTP 方法列表，为空表示不限制操作
   */
  private java.util.List<String> scopeOperates;

  /**
   * 过期时间戳，毫秒
   */
  private Long expireTime;

  /**
   * 状态：1 正常，0 已吊销
   */
  private Integer status;

  /**
   * 创建时间戳，毫秒
   */
  private Long createTime;

  /**
   * 最近一次使用时间戳，毫秒
   */
  private Long lastUsedTime;
}
