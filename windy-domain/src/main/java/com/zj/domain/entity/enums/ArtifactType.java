package com.zj.domain.entity.enums;

/**
 * 不可变制品类型。
 *
 * <p>P1 先跑通 JAR，IMAGE / DIST 预留给镜像与静态资源包。</p>
 *
 * @author guyuelan
 */
public enum ArtifactType {
  JAR("JAR", "JAR包"),
  IMAGE("IMAGE", "容器镜像"),
  DIST("DIST", "静态资源包"),;

  private final String type;
  private final String desc;

  ArtifactType(String type, String desc) {
    this.type = type;
    this.desc = desc;
  }

  public String getType() {
    return type;
  }

  public String getDesc() {
    return desc;
  }
}
