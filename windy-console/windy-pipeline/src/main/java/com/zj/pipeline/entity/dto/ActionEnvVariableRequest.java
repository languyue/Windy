package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 调用环境变量创建/更新请求。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvVariableRequest {

  /**
   * 变量名
   */
  private String key;

  /**
   * 变量值，更新敏感变量时传掩码或留空表示保留原值
   */
  private String value;

  /**
   * 是否敏感变量
   */
  private Boolean secret;

  /**
   * 变量描述
   */
  private String desc;

  /**
   * 变量描述（兼容字段）
   */
  private String description;
}
