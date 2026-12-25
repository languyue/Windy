package com.zj.domain.entity.enums;

/**
 * 阶段部署状态。
 *
 * @author guyuelan
 */
public enum DeployStatus {
  DEPLOYED(1, "已部署"),
  DEPLOYING(2, "部署中"),
  DEPLOY_FAIL(3, "部署失败"),
  ROLLED_BACK(4, "已回滚"),;

  private final Integer type;
  private final String desc;

  DeployStatus(Integer type, String desc) {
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
