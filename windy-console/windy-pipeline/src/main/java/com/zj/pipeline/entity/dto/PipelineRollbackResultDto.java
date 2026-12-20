package com.zj.pipeline.entity.dto;

import lombok.Data;

/**
 * 回滚触发结果。
 *
 * @author guyuelan
 */
@Data
public class PipelineRollbackResultDto {

  /**
   * 本次回滚产生的执行历史ID
   */
  private String historyId;
}
