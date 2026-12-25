package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentMemberVO {

  /**
   * 用户Id
   */
  private String userId;

  /**
   * 用户名
   */
  private String userName;

  /**
   * 昵称
   */
  private String nickName;

  /**
   * 角色 OWNER/MEMBER
   */
  private String role;
}
