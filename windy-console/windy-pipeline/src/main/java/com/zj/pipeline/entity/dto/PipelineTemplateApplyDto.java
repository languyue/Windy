package com.zj.pipeline.entity.dto;

import lombok.Data;

import javax.validation.constraints.NotEmpty;

/**
 * 模版应用为阶段流水线的请求体。
 *
 * <p>stage 仅支持 staging/prod。serviceId 为空表示全局默认流水线（所有应用共用），
 * 非空表示为指定应用创建专用流水线。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineTemplateApplyDto {

  /**
   * 目标阶段 staging/prod
   */
  @NotEmpty(message = "阶段不能为空")
  private String stage;

  /**
   * 指定应用ID：为空表示全局默认（所有应用共用），非空表示该应用专用
   */
  private String serviceId;

  /**
   * 流水线名称，为空时按规则生成
   */
  private String pipelineName;
}
