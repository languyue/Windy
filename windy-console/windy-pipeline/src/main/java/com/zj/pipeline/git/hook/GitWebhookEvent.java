package com.zj.pipeline.git.hook;

import lombok.Builder;
import lombok.Data;

/**
 * 归一化后的Git Webhook事件。
 *
 * @author guyuelan
 */
@Data
@Builder
public class GitWebhookEvent {

  /**
   * 平台标识 github/gitlab/gitea
   */
  private String platform;

  /**
   * GitType枚举名 Github/Gitlab/Gitea
   */
  private String gitType;

  /**
   * 平台投递唯一ID
   */
  private String deliveryId;

  /**
   * 事件类型 push/pull_request/pull_request_review
   */
  private String eventType;

  /**
   * 归一化动作 GitPrAction
   */
  private String action;

  /**
   * 推送事件原始仓库标识（兼容原匹配逻辑）
   */
  private String repository;

  /**
   * 仓库git地址
   */
  private String repoUrl;

  /**
   * 仓库全名 owner/repo（统一小写）
   */
  private String repoFullName;

  /**
   * 仓库名称
   */
  private String repoName;

  /**
   * 推送分支或PR源分支
   */
  private String branch;

  /**
   * PR目标分支
   */
  private String targetBranch;

  /**
   * PR/MR编号
   */
  private Integer prNumber;

  /**
   * PR标题
   */
  private String prTitle;

  /**
   * PR描述
   */
  private String prDescription;

  /**
   * PR状态 OPEN/MERGED/CLOSED
   */
  private String prState;

  /**
   * PR页面地址
   */
  private String prUrl;

  /**
   * PR作者
   */
  private String prAuthor;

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
   * 评审人
   */
  private String reviewer;

  /**
   * 评审状态 APPROVED/CHANGES_REQUESTED/COMMENTED/DISMISSED/PENDING
   */
  private String reviewState;

  /**
   * 操作人
   */
  private String operator;

  /**
   * 匹配到的服务ID，仅推送事件填充
   */
  private String relatedServiceId;
}
