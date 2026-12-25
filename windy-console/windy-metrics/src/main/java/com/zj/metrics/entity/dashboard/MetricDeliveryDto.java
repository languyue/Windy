package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 交付效率。
 *
 * @author guyuelan
 */
@Data
public class MetricDeliveryDto {

  private CycleBreakdown cycleBreakdown;

  private WipStatus wipStatus;

  private FlowTrend flowTrend;

  /**
   * 需求价值类型分布
   */
  private List<DemandType> demandTypes;

  @Data
  public static class CycleBreakdown {

    private List<String> buckets;

    private List<Phase> phases;
  }

  @Data
  public static class Phase {

    private String key;

    private String name;

    private List<Double> data;
  }

  @Data
  public static class WipStatus {

    private Integer total;

    private List<WipItem> items;
  }

  @Data
  public static class WipItem {

    private String key;

    private String name;

    private Integer value;
  }

  @Data
  public static class FlowTrend {

    private List<String> buckets;

    private List<Series> series;
  }

  @Data
  public static class Series {

    private String key;

    private String name;

    private String unit;

    private List<Double> data;
  }

  @Data
  public static class DemandType {

    private String name;

    private Integer count;

    private Integer workload;
  }
}
