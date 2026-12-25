package com.zj.domain.entity.bo.service;

import lombok.Data;

@Data
public class EnvironmentRenewLogBO {

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 原到期时间
   */
  private Long oldExpireAt;

  /**
   * 新到期时间
   */
  private Long newExpireAt;

  /**
   * 续期原因
   */
  private String reason;

  /**
   * 操作人Id
   */
  private String operatorId;

  /**
   * 操作人名称
   */
  private String operatorName;

  /**
   * 创建时间
   */
  private Long createTime;
}
