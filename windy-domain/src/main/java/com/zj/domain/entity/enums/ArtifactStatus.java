package com.zj.domain.entity.enums;

/**
 * 制品状态：一次构建产出的不可变制品的生命周期。
 *
 * @author guyuelan
 */
public enum ArtifactStatus {
  AVAILABLE(1, "可用"),
  BUILDING(2, "构建中"),
  BUILD_FAIL(3, "构建失败"),
  DEPRECATED(4, "已废弃"),;

  private final Integer type;
  private final String desc;

  ArtifactStatus(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }

  public Integer getType() {
    return type;
  }

  public String getDesc() {
    return desc;
  }
}
