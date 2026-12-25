package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 回滚请求：stage 必传，artifactId 与 deploymentId 二选一。
 *
 * @author guyuelan
 */
@Data
public class PipelineRollbackDto {

  /**
   * 目标阶段 staging/prod
   */
  private String stage;

  /**
   * 回滚目标制品ID
   */
  private String artifactId;

  /**
   * 回滚目标部署记录ID，传了则取该记录的制品
   */
  private String deploymentId;
}
