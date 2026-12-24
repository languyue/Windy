package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

/**
 * Action 调用环境变量（敏感变量落库为密文）。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvVarBO {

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
   * 变量值，敏感变量为加密后密文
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

  private Long createTime;

  private Long updateTime;
}
