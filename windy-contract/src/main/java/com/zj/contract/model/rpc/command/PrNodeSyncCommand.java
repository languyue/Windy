package com.zj.contract.model.rpc.command;

import lombok.Data;

import java.util.List;

/**
 * console 向 master 下发的PR节点状态同步命令。
 *
 * @author guyuelan
 */
@Data
public class PrNodeSyncCommand {

  /**
   * 流水线执行历史ID
   */
  private String historyId;

  /**
   * PR记录ID
   */
  private String prId;

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 目标节点执行类型 PR_REVIEW / PR_MERGE，为空时匹配所有PR节点
   */
  private String executeType;

  /**
   * 目标节点状态，取值见 ProcessStatus
   */
  private Integer status;

  /**
   * 节点结果消息
   */
  private List<String> messageList;

  /**
   * 是否终止整条流水线（PR被关闭或外部合并）
   */
  private Boolean terminateHistory;
}
