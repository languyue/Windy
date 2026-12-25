package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

import java.util.List;

/**
 * 流水线阶段执行状态。
 *
 * <p>按 pipeline_stage 分组展示节点执行结果，status 由该阶段内节点的执行结果聚合得出，
 * 阶段内还没有任何节点记录时为空。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineStageStatus {

  /**
   * 阶段ID
   */
  private String stageId;

  /**
   * 阶段名称
   */
  private String stageName;

  /**
   * 阶段状态，取值同 {@link com.zj.contract.support.enums.ProcessStatus}
   */
  private Integer status;

  /**
   * 阶段内节点的执行状态
   */
  private List<NodeStatus> nodes;
}
