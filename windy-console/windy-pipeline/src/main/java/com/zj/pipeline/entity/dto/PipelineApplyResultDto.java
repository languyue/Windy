package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 模版应用结果。
 *
 * @author guyuelan
 */
@Data
public class PipelineApplyResultDto {

  /**
   * 新建的流水线ID
   */
  private String pipelineId;

  /**
   * 因流水线替换而被重置节点参数的服务数量
   */
  private Integer resetAffected;
}
