package com.zj.infrastructure.entity.po.pipeline;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * @author guyuelan
 */
@Data
@TableName("pipeline_action_env")
public class ActionEnv {

  private Long id;

  private String envId;

  private String envName;

  private String baseUrl;

  /**
   * 环境状态：PENDING 待检测 / AVAILABLE 可用
   */
  private String status;

  private String remark;

  private Long createTime;

  private Long updateTime;
}
