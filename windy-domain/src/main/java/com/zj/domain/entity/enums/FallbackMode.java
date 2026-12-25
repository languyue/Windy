package com.zj.domain.entity.enums;

import lombok.Getter;

/**
 * 项目环境兜底模式
 */
@Getter
public enum FallbackMode {
  NONE(0, "未启用兜底"),
  K8S_SERVICE(1, "K8s 服务名兜底"),
  REGISTRY_NAMESPACE(2, "注册中心命名空间");

  private final Integer type;
  private final String desc;

  FallbackMode(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
