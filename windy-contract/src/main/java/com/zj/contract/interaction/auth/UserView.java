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
}
