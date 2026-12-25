package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("environment_member")
public class EnvironmentMember {

  private Long id;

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
