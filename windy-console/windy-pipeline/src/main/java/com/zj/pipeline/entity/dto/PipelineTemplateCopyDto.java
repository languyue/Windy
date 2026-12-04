package com.zj.pipeline.entity.dto;

import lombok.Data;

import javax.validation.constraints.NotEmpty;

/**
 * 模版复制到服务的请求体。
 *
 * @author guyuelan
 */
@Data
public class PipelineTemplateCopyDto {

  /**
   * 目标服务Id
   */
  @NotEmpty(message = "服务Id不能为空")
  private String serviceId;

  /**
   * 目标阶段 dev/staging/prod
   */
  @NotEmpty(message = "阶段不能为空")
  private String stage;

  /**
   * 流水线名称，为空时按「模版名称-阶段」生成
   */
  private String pipelineName;
}
