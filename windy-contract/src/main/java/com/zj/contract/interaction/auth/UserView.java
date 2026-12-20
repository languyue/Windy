package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 用户对外视图，只暴露展示所需字段，避免密码哈希等敏感数据出站。
 *
 * @author guyuelan
 */
@Data
public class UserView {

  private String userId;

  private String userName;

  private String nickName;

  private String groupId;

  private String groupName;

  /**
   * 登录后是否需要重置密码 1 是 0 否
   */
  private Integer passwordResetRequired;

  /**
   * 用户状态 1 正常 0 冻结
   */
  private Integer status;

  private Long createTime;

  private Long updateTime;

  /**
   * 最后登录时间戳（毫秒）
   */
  private Long lastLoginTime;

  /**
   * 最后登录IP
   */
  private String lastLoginIp;

  /**
   * 账号当前是否处于登录失败锁定状态
   */
  private Boolean locked;

  /**
   * 锁定截止时间戳（毫秒），未锁定为空
   */
  private Long lockedUntil;

  /**
   * 密码最后修改时间戳（毫秒）
   */
  private Long passwordUpdateTime;

  /**
   * 密码是否已过期需要修改
   */
  private Boolean passwordExpired;

  /**
   * 是否已启用两步验证
   */
  private Boolean mfaEnabled;
}
