package com.zj.contract.interaction.git;

import lombok.Data;

/**
 * 创建Pull/Merge Request的参数。
 *
 * @author guyuelan
 */
@Data
public class GitPullRequestCreate {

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
   * 是否草稿
   */
  private Boolean draft;
}
