package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("environment_variable")
public class EnvironmentVariable {

  private Long id;

  /**
   * 变量Id
   */
  private String variableId;

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 变量名
   */
  private String varKey;

  /**
   * 变量值（敏感变量为加密后密文）
   */
  private String varValue;

  /**
   * 是否敏感 0 否 1 是
   */
  private Integer isSecret;

  /**
   * 变量描述
   */
  private String description;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
