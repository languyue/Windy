package com.zj.domain.entity.bo.service;

import lombok.Data;

@Data
public class EnvironmentVariableBO {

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
   * 变量值（敏感变量落库为密文）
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
