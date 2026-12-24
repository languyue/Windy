package com.zj.domain.entity.bo.pipeline;

import java.util.List;
import lombok.Data;

/**
 * 流水线执行时的阶段拓扑快照，随执行历史落库。
 *
 * <p>历史进度与阶段流程按执行当时的结构聚合，流水线后续编排增删阶段或节点
 * 不会改写已有历史的展示。</p>
 *
 * @author guyuelan
 */
@Data
public class PipelineStageSnapshot {

  /**
   * 阶段ID
   */
  private String stageId;

  /**
   * 阶段名称
   */
  private String stageName;

  /**
   * 阶段类型，与 pipeline_stage.type 一致
   */
  private Integer type;

  /**
   * 排序
   */
  private Integer sortOrder;

  /**
   * 阶段下的节点快照
   */
  private List<NodeSnapshot> nodes;

  @Data
  public static class NodeSnapshot {

    /**
     * 节点ID
     */
    private String nodeId;

    /**
     * 节点名称
     */
    private String nodeName;

    /**
     * 节点执行的动作ID
     */
    private String actionId;

    /**
     * 是否并行执行
     */
    private Boolean parallel;
  }
}
