package com.zj.metrics.entity.dashboard;

import java.util.List;
import lombok.Data;

/**
 * 研发效能看板 - 风险项。
 *
 * @author guyuelan
 */
@Data
public class MetricRisksDto {

  private Summary summary;

  private List<RiskItem> items;

  @Data
  public static class Summary {

    private Integer overdue;

    private Integer aging;

    private Integer blocked;
  }

  @Data
  public static class RiskItem {

    private String id;

    private String title;

    /**
     * demand/bug
     */
    private String type;

    private String typeName;

    private String status;

    private String owner;

    private Integer stayDays;

    private Integer overDays;

    /**
     * overdue/blocked/aging
     */
    private String risk;

    private String spaceId;

    private String riskName;
  }
}
