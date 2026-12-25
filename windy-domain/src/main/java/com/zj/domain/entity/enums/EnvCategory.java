package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 环境类别
 */
@Getter
public enum EnvCategory {
  UNIFIED(1, "统一环境"),
  PROJECT(2, "项目环境");

  private final Integer type;
  private final String desc;

  EnvCategory(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
