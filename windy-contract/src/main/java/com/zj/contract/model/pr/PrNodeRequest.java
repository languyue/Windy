package com.zj.contract.model.pr;

import lombok.Data;

/**
 * master 执行PR节点时向 console 查询/操作PR的请求。
 *
 * @author guyuelan
 */
@Data
public class PrNodeRequest {

  /**
   * PR记录ID
   */
  private String prId;

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 流水线执行历史ID
   */
  private String historyId;

  /**
   * 节点ID
   */
  private String nodeId;

  /**
   * 节点记录ID
   */
  private String recordId;

  /**
   * 运行分支
   */
  private String branch;

  /**
   * 操作人
   */
  private String operator;
}
