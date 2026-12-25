package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentAppVO {

  private String serviceId;

  private String serviceName;

  private String version;

  private String deployTime;

  private String deployStatus;

  private Integer localInstanceCount;

  private Integer fallbackInstanceCount;

  private String message;
}
