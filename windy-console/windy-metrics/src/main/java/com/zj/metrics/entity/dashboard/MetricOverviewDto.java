package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 总览指标。
 *
 * @author guyuelan
 */
@Data
public class MetricOverviewDto {

  /**
   * 统计周期天数
   */
  private Integer days;

  /**
   * 第一排 KPI 指标
   */
  private List<Kpi> kpis;

  @Data
  public static class Kpi {

    private String key;

    private String label;

    private Double value;

    private String unit;

    /**
     * 环比变化率，上周期为 0 时记为 0
     */
    private Double delta;

    /**
     * 正向方向 up/down
     */
    private String goodWhen;

    private String hint;

    /**
     * 补充说明，如 P85、环境标注
     */
    private String extra;

    /**
     * 分桶趋势
     */
    private List<Double> trend;

    /**
     * 是否异常
     */
    private Boolean abnormal;

    /**
     * 异常原因描述
     */
    private String abnormalText;
  }
}
