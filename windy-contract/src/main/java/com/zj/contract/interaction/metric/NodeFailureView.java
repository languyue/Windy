package com.zj.contract.interaction.metric;

import lombok.Data;

/**
 * 流水线节点失败次数统计视图。
 *
 * @author guyuelan
 */
@Data
public class NodeFailureView {

  /**
   * 节点名称
   */
  private String nodeName;

  /**
   * 失败次数
   */
  private Integer count;
}
