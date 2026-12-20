package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("environment_renew_log")
public class EnvironmentRenewLog {

  private Long id;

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
