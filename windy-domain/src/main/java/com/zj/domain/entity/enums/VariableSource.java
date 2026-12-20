package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 环境变量来源：自有、继承基线、覆盖基线
 */
@Getter
public enum VariableSource {
  OWN(1, "自有"),
  INHERITED(2, "继承"),
  OVERRIDE(3, "覆盖");

  private final Integer type;
  private final String desc;

  VariableSource(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
