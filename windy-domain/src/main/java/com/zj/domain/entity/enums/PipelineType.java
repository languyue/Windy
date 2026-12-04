package com.zj.domain.entity.enums;

/**
 * @author guyuelan
 * @since 2022/6/13
 */
public enum PipelineType {
  PUBLISH(1, "主流水线"),
  SCHEDULE(2, "定时流水线"),
  CUSTOM(3, "自定义流水线"),
  /**
   * 阶段发布流水线：由服务按 dev/staging/prod 绑定，人工选择分支逐步推进。
   * 与主流水线的区别是构建分支取本次运行指定的分支，不消费待发布队列。
   */
  STAGE(4, "阶段发布流水线"),;

  private Integer type;
  private String desc;

  PipelineType(Integer type, String desc) {
    this.type = type;
    this.desc = desc;
  }

  public Integer getType() {
    return type;
  }
}
