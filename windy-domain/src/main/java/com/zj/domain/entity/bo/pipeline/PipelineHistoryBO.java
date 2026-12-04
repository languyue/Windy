package com.zj.domain.entity.bo.pipeline;

import com.zj.contract.pipeline.PipelineConfig;
import lombok.Data;
import javax.validation.constraints.NotEmpty;

/**
 * @author guyuelan
 * @since 2021/10/15
 */
@Data
public class PipelineHistoryBO {

  /**
   * 流水线Id
   * */
  @NotEmpty
  private String pipelineId;

  /**
   * 历史ID
   */
  private String historyId;

  /**
   * 流水线名称
   * */
  @NotEmpty
  private String pipelineName;

  /**
   * 流水线执行的分支
   * */
  @NotEmpty
  private String branch;

  /**
   * 流水线配置
   * */
  private PipelineConfig pipelineConfig;

  /**
   * 流水线结果
   * */
  @NotEmpty
  private Integer pipelineStatus;

  /**
   * 运行分支的提交ID
   * */
  private String commitId;

  /**
   * 提交人
   * */
  private String commitUser;

  /**
   * 提交说明
   * */
  private String commitMessage;

  /**
   * 当前或最后执行的阶段ID
   * */
  private String currentStageId;

  /**
   * 当前或最后执行的阶段名称，列表展示用
   * */
  private String currentStageName;

  /**
   * 阶段总数与已完成的阶段数，列表展示用
   * */
  private Integer stageTotal;

  private Integer stageDone;

  /**
   * 运行开始时间
   * */
  private Long startTime;

  /**
   * 运行结束时间
   * */
  private Long endTime;

  /**
   * 运行耗时(毫秒)
   * */
  private Long duration;

  /**
   * 触发来源，取值见 {@link com.zj.contract.enums.PipelineTriggerType}
   * */
  private Integer triggerType;

  /**
   * 创建时间
   * */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
