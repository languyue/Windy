package com.zj.contract.model.pr;

import lombok.Data;

import java.util.List;

/**
 * console 处理PR节点查询或合并后的结果。
 *
 * @author guyuelan
 */
@Data
public class PrNodeSyncResult {

  /**
   * 操作是否成功，false时status为空表示需要继续保持运行等待后续同步
   */
  private boolean success;

  /**
   * 建议的节点状态，取值见 ProcessStatus，为空表示保持不变
   */
  private Integer status;

  /**
   * 节点结果消息
   */
  private List<String> messageList;

  /**
   * 结果说明
   */
  private String message;

  /**
   * 是否需要终止整条流水线
   */
  private boolean terminateHistory;

  /**
   * 合并提交SHA
   */
  private String mergeCommitSha;

  /**
   * 创建的tag名称
   */
  private String tagName;

  /**
   * PR当前状态 OPEN/MERGED/CLOSED
   */
  private String prState;
}
