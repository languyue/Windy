package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

/**
 * Action 调用环境：第三方接口的一组参数与凭据集合，与部署环境无关。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvBO {

  private Long id;

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 环境名称
   */
  private String envName;

  /**
   * 接口基准地址
   */
  private String baseUrl;

  /**
   * 环境状态：PENDING 待检测 / AVAILABLE 可用
   */
  private String status;

  /**
   * 描述
   */
  private String remark;

  private Long createTime;

  private Long updateTime;
}
