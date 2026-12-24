package com.zj.contract.interaction.git;

import lombok.Data;

/**
 * PR/MR的一条评审记录。
 *
 * @author guyuelan
 */
@Data
public class GitPullRequestReview {

  public static final String STATE_APPROVED = "APPROVED";
  public static final String STATE_CHANGES_REQUESTED = "CHANGES_REQUESTED";
  public static final String STATE_COMMENTED = "COMMENTED";
  public static final String STATE_DISMISSED = "DISMISSED";
  public static final String STATE_PENDING = "PENDING";

  /**
   * 评审人
   */
  private String reviewer;

  /**
   * 归一化评审状态 APPROVED/CHANGES_REQUESTED/COMMENTED/DISMISSED/PENDING
   */
  private String state;

  /**
   * 评审提交时间（毫秒）
   */
  private Long submittedAt;

  /**
   * 评审正文
   */
  private String body;
}
