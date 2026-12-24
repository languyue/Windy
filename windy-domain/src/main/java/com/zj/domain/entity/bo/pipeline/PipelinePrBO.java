package com.zj.domain.entity.bo.pipeline;

import lombok.Data;

/**
 * PR发布记录，Git平台PR在Windy侧的同步快照。
 *
 * @author guyuelan
 */
@Data
public class PipelinePrBO {

  /**
   * PR状态：进行中
   */
  public static final String STATE_OPEN = "OPEN";

  /**
   * PR状态：已合并
   */
  public static final String STATE_MERGED = "MERGED";

  /**
   * PR状态：已关闭
   */
  public static final String STATE_CLOSED = "CLOSED";

  /**
   * CR状态：待审核
   */
  public static final String REVIEW_PENDING = "PENDING";

  /**
   * CR状态：审核通过
   */
  public static final String REVIEW_APPROVED = "APPROVED";

  /**
   * CR状态：需要修改
   */
  public static final String REVIEW_CHANGES_REQUESTED = "CHANGES_REQUESTED";

  /**
   * Windy PR记录ID
   */
  private String prId;

  /**
   * 服务ID
   */
  private String serviceId;

  /**
   * 关联代码变更ID
   */
  private String changeId;

  /**
   * Git平台 github/gitlab/gitea
   */
  private String platform;

  /**
   * 仓库完整名称
   */
  private String repoFullName;

  /**
   * Git平台PR编号
   */
  private Integer prNumber;

  /**
   * PR标题
   */
  private String title;

  /**
   * PR描述
   */
  private String description;

  /**
   * 源分支
   */
  private String sourceBranch;

  /**
   * 目标分支
   */
  private String targetBranch;

  /**
   * PR创建人(平台账号)
   */
  private String author;

  /**
   * PR在Git平台的地址
   */
  private String prUrl;

  /**
   * PR状态 OPEN/MERGED/CLOSED
   */
  private String state;

  /**
   * CR审核状态 PENDING/APPROVED/CHANGES_REQUESTED
   */
  private String reviewStatus;

  /**
   * 要求CR人数
   */
  private Integer requiredCrCount;

  /**
   * 已通过CR人数
   */
  private Integer approvedCount;

  /**
   * 已通过CR的审核人列表
   */
  private String approvers;

  /**
   * 源分支最新提交SHA
   */
  private String headSha;

  /**
   * 合并提交SHA
   */
  private String mergeCommitSha;

  /**
   * 是否草稿PR
   */
  private Boolean draft;

  /**
   * 合并后创建tag
   */
  private Boolean createTag;

  /**
   * 合并后删除源分支
   */
  private Boolean deleteSourceBranch;

  /**
   * 合并后创建的tag名称
   */
  private String tagName;

  /**
   * PR发布流水线ID
   */
  private String pipelineId;

  /**
   * 当前关联的PR流水线执行历史ID
   */
  private String pipelineHistoryId;

  /**
   * 最近一次Git操作人
   */
  private String lastOperator;

  /**
   * 最近一次Git动作
   */
  private String lastAction;

  /**
   * 最近一次操作说明
   */
  private String lastMessage;

  /**
   * 最近一次Git操作时间
   */
  private Long lastActionTime;

  /**
   * 合并人
   */
  private String mergedBy;

  /**
   * 合并时间
   */
  private Long mergedTime;

  /**
   * 关闭人
   */
  private String closedBy;

  /**
   * 关闭时间
   */
  private Long closedTime;

  /**
   * 最近一次同步Git状态时间
   */
  private Long lastSyncTime;

  /**
   * 创建人ID
   */
  private String createUser;

  /**
   * 创建时间戳(毫秒)
   */
  private Long createTime;

  /**
   * 更新时间戳(毫秒)
   */
  private Long updateTime;
}
