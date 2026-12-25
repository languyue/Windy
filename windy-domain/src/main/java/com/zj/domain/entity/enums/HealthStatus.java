package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 环境健康状态
 */
@Getter
public enum HealthStatus {
  UNKNOWN(0, "未检测"),
  HEALTHY(1, "检测正常"),
  UNHEALTHY(2, "检测失败");

  private final Integer type;
  private final String desc;

  HealthStatus(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
