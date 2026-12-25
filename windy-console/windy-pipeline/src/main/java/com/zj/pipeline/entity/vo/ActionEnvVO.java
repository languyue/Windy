package com.zj.pipeline.entity.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.List;

/**
 * Action 调用环境展示对象。
 *
 * @author guyuelan
 */
@Data
public class ActionEnvVO {

  private String envId;

  private String envName;

  private String baseUrl;

  /**
   * 环境状态：PENDING / AVAILABLE
   */
  private String status;

  private String remark;

  private Long createTime;

  private Long updateTime;

  private List<ActionEnvVariableVO> variables = new ArrayList<>();
}
