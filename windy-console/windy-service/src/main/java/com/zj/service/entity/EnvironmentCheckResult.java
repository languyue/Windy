package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentCheckResult {

  private Boolean healthy;

  private String message;

  public static EnvironmentCheckResult of(boolean healthy, String message) {
    EnvironmentCheckResult result = new EnvironmentCheckResult();
    result.setHealthy(healthy);
    result.setMessage(message);
    return result;
  }
}
