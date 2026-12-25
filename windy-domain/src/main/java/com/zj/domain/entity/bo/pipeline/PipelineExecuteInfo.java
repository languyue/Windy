package com.zj.domain.entity.bo.pipeline;

import java.util.List;
import lombok.Builder;
import lombok.Data;

/**
 * @author guyuelan
 * @since 2023/4/6
 */
@Data
@Builder
public class PipelineExecuteInfo {

  private List<NodeStatus> nodeStatusList;

  private Integer pipelineStatus;

  /**
   * 本次运行所属流水线的阶段编排，供前端展示阶段进度
   */
  private List<PipelineStageStatus> stageList;

  /**
   * 当前或最后执行的阶段ID
   */
  private String currentStageId;
}

