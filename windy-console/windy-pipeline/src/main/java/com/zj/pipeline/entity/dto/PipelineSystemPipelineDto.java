package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 阶段系统流水线展示信息。
 *
 * @author guyuelan
 */
@Data
public class PipelineSystemPipelineDto {

  /**
   * 阶段 staging/prod
   */
  private String stage;

  /**
   * 流水线ID，未配置时为空
   */
  private String pipelineId;

  /**
   * 流水线名称
   */
  private String pipelineName;

  /**
   * 归属服务ID，全局默认流水线为空，应用专用流水线为应用ID
   */
  private String serviceId;

  /**
   * 归属服务名称
   */
  private String serviceName;

  /**
   * 来源模版ID
   */
  private String templateId;

  /**
   * 来源模版名称
   */
  private String templateName;

  /**
   * 阶段数量
   */
  private Integer stageCount;

  /**
   * 更新时间
   */
  private Long updateTime;

  /**
   * 流水线归属 system=全局默认 service=应用专用
   */
  private String scope;
}
