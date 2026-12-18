package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 质量。
 *
 * @author guyuelan
 */
@Data
public class MetricQualityDto {

  private BugTrend bugTrend;

  private List<QualityMetric> metrics;

  private List<EnvItem> envDistribution;

  @Data
  public static class BugTrend {

    private List<String> buckets;

    private List<Integer> newBugs;

    private List<Integer> closedBugs;

    private List<Integer> openBugs;
  }

  @Data
  public static class QualityMetric {

    private String key;

    private String label;

    private Double value;

    private String unit;

    private Double delta;

    private String goodWhen;

    private String hint;
  }

  @Data
  public static class EnvItem {

    private String name;

    private Integer value;
  }
}
