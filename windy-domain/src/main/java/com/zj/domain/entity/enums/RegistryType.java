package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 注册中心类型
 */
@Getter
public enum RegistryType {
  NACOS("NACOS"),
  ZOOKEEPER("ZOOKEEPER");

  private final String type;

  RegistryType(String type) {
    this.type = type;
  }
}
