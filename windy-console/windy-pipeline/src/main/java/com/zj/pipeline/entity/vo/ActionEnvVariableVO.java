package com.zj.pipeline.entity.vo;

import lombok.Data;

/**
 * 调用环境变量展示对象：敏感变量只返回掩码，不返回明文。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvVariableVO {

  private String variableId;

  /**
   * 变量名
   */
  private String key;

  /**
   * 变量值，敏感变量为空
   */
  private String value;

  /**
   * 是否敏感变量
   */
  private Boolean secret;

  /**
   * 敏感变量掩码
   */
  private String mask;

  /**
   * 变量描述
   */
  private String desc;

  /**
   * 变量描述（兼容字段）
   */
  private String description;
}
