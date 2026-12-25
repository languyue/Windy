package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 工程效能。
 *
 * @author guyuelan
 */
@Data
public class MetricEfficiencyDto {

  private PipelineTrend pipelineTrend;

  private List<StageItem> stages;

  private List<FailureNode> failureNodes;

  @Data
  public static class PipelineTrend {

    private List<String> buckets;

    private List<Integer> success;

    private List<Integer> failed;

    /**
     * 平均执行时长（分钟）
     */
    private List<Double> avgDuration;
  }

  @Data
  public static class StageItem {

    private String key;

    private String name;

    private Double value;

    private String unit;
  }

  @Data
  public static class FailureNode {

    private String name;

    private Integer count;
  }
}
