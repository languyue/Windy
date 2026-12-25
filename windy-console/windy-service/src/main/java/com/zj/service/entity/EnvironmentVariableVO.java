package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentVariableVO {

  private String variableId;

  private String varKey;

  private String varValue;

  private Boolean isSecret;

  private String description;

  /**
   * 变量来源 1 自有 2 继承 3 覆盖
   */
  private Integer source;

  /**
   * 当前环境是否可编辑
   */
  private Boolean editable;
}
