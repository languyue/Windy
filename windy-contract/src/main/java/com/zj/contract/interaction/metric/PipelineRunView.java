package com.zj.contract.interaction.metric;

import lombok.Data;

/**
 * 流水线执行记录的最小只读视图，供效能指标域聚合部署与构建指标使用。
 *
 * @author guyuelan
 */
@Data
public class PipelineRunView {

  /**
   * 执行记录ID
   */
  private String historyId;

  /**
   * 流水线ID
   */
  private String pipelineId;

  /**
   * 流水线名称
   */
  private String pipelineName;

  /**
   * 执行阶段 dev/staging/prod，手工流水线为空
   */
  private String stage;

  /**
   * 执行状态，取值见 ProcessStatus
   */
  private Integer pipelineStatus;

  /**
   * 开始时间（毫秒时间戳）
   */
  private Long startTime;

  /**
   * 结束时间（毫秒时间戳）
   */
  private Long endTime;

  /**
   * 执行耗时（毫秒）
   */
  private Long duration;

  /**
   * 创建时间（毫秒时间戳）
   */
  private Long createTime;
}
