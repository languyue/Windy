package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 稳定性。
 *
 * @author guyuelan
 */
@Data
public class MetricStabilityDto {

  private DeployTrend deployTrend;

  private Summary summary;

  private Health health;

  @Data
  public static class DeployTrend {

    private List<String> buckets;

    private List<Integer> success;

    private List<Integer> failed;

    private List<Double> failureRate;
  }

  @Data
  public static class Summary {

    private Integer total;

    private Integer success;

    private Integer failed;
  }

  @Data
  public static class Health {

    private Integer score;

    private List<HealthItem> composition;
  }

  @Data
  public static class HealthItem {

    private String key;

    private String name;

    private Double value;

    private String unit;

    /**
     * 是否为逆向指标（数值越低越好）
     */
    private Boolean reverse;
  }
}
