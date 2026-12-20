package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentStatusRequest {

  /**
   * 目标状态 2 可用 3 停用
   */
  private Integer envStatus;
}
