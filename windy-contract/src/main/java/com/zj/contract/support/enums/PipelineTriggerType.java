package com.zj.contract.support.enums;

import lombok.Getter;

/**
 * 流水线运行历史的触发来源。
 *
 * <p>与 pipeline.execute_type 区分：execute_type 描述流水线配置的触发方式（手动/push/merge），
 * 这里描述某一次运行实际由什么触发，定时运行只在运行历史上有意义。</p>
 *
 * @author guyuelan
 */
@Getter
public enum PipelineTriggerType {
  MANUAL(1, "手动运行"),
  CODE_PUSH(2, "代码提交触发"),
  SCHEDULE(3, "定时触发"),
  RERUN(4, "重跑"),
  ROLLBACK(5, "回滚"),
  PR(6, "PR发布触发"),
  ;

  private final int type;
  private final String desc;

  PipelineTriggerType(int type, String desc) {
    this.type = type;
    this.desc = desc;
  }
}
