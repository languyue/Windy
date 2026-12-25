package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 统一环境级别
 */
@Getter
public enum EnvLevel {
  DEVELOP(1, "开发"),
  TEST(2, "测试"),
  STAGING(3, "预发"),
  PROD(4, "生产"),
  CUSTOM(9, "自定义");

  private final Integer type;
  private final String desc;

  EnvLevel(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
