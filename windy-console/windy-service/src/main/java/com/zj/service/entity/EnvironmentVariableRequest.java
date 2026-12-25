package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentVariableRequest {

  private String varKey;

  private String varValue;

  private Boolean isSecret;

  private String description;
}
