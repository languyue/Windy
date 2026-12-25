package com.zj.contract.interaction.git;

import lombok.Data;

/**
 * 归一化后的Git平台Pull/Merge Request信息。
 *
 * @author guyuelan
 */
@Data
public class GitPullRequest {

  public static final String STATE_OPEN = "OPEN";
  public static final String STATE_MERGED = "MERGED";
  public static final String STATE_CLOSED = "CLOSED";

  /**
   * 仓库内PR/MR编号
   */
  private Integer number;

  /**
   * 标题
   */
  private String title;

  /**
   * 描述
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
   * 仓库全名 owner/repo（GitLab为path_with_namespace，统一小写）
   */
  private String repoFullName;

  /**
   * 作者
   */
  private String author;

  /**
   * 页面地址
   */
  private String webUrl;

  /**
   * 状态 OPEN/MERGED/CLOSED
   */
  private String state;

  /**
   * 是否草稿
   */
  private Boolean draft;

  /**
   * 源分支最新提交sha
   */
  private String headSha;

  /**
   * 合并提交sha
   */
  private String mergeCommitSha;

  /**
   * 是否已合并
   */
  private Boolean merged;

  /**
   * 合并人
   */
  private String mergedBy;

  /**
   * 合并时间（毫秒）
   */
  private Long mergedTime;

  /**
   * 关闭人
   */
  private String closedBy;

  /**
   * 关闭时间（毫秒）
   */
  private Long closedTime;

  /**
   * 创建时间（毫秒）
   */
  private Long createTime;

  /**
   * 更新时间（毫秒）
   */
  private Long updateTime;
}
