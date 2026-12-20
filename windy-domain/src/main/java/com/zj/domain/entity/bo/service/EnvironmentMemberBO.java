package com.zj.domain.entity.bo.service;

import lombok.Data;

@Data
public class EnvironmentMemberBO {

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 成员用户Id
   */
  private String userId;

  /**
   * 成员角色 OWNER/MEMBER
   */
  private String role;

  /**
   * 创建时间
   */
  private Long createTime;
}
