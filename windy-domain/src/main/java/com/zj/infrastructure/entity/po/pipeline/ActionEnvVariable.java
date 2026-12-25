package com.zj.infrastructure.entity.po.pipeline;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * @author guyuelan
 */
@Data
@TableName("pipeline_action_env_var")
public class ActionEnvVariable {

  private Long id;

  private String variableId;

  private String envId;

  private String varKey;

  private String varValue;

  private Integer isSecret;

  private String description;

  private Long createTime;

  private Long updateTime;
}
