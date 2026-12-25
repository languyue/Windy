package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 环境状态
 */
@Getter
public enum EnvStatus {
  CREATING(1, "创建中"),
  ACTIVE(2, "可用"),
  DISABLED(3, "停用"),
  CREATE_FAILED(4, "创建失败"),
  ARCHIVED(5, "已归档");

  private final Integer type;
  private final String desc;

  EnvStatus(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
