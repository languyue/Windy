package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 调用环境创建/更新请求。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvRequest {

  /**
   * 环境名称
   */
  private String envName;

  /**
   * 接口基准地址
   */
  private String baseUrl;

  /**
   * 描述
   */
  private String remark;
}
