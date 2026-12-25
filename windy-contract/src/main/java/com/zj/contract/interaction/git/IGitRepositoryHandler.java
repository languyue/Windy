package com.zj.contract.interaction.git;


import java.util.Collections;
import java.util.List;

/**
 * @author guyuelan
 * @since 2023/3/10
 */
public interface IGitRepositoryHandler {

  String gitType();

  default List<CommitMessage> getBranchCommits(String branch, GitAccessInfo accessInfo){
    return Collections.emptyList();
  }

  /**
   * 创建分支
   */
  void createBranch(String branchName, GitAccessInfo accessInfo);

  /**
   * 删除分支
   */
  void deleteBranch(String branchName, GitAccessInfo accessInfo);

  /**
   * 查看分支列表
   */
  List<String> listBranch(GitAccessInfo accessInfo);

  /**
   * 查询仓库列表
   */
  void checkRepository(GitAccessInfo accessInfo);

  /**
   * 创建Pull/Merge Request
   */
  default GitPullRequest createPullRequest(GitPullRequestCreate create, GitAccessInfo accessInfo) {
    return null;
  }

  /**
   * 查询Pull/Merge Request详情
   */
  default GitPullRequest getPullRequest(Integer number, GitAccessInfo accessInfo) {
    return null;
  }

  /**
   * 查询源分支对应的未关闭Pull/Merge Request
   */
  default GitPullRequest findOpenPullRequest(String sourceBranch, GitAccessInfo accessInfo) {
    return null;
  }

  /**
   * 关闭Pull/Merge Request
   */
  default GitPullRequest closePullRequest(Integer number, GitAccessInfo accessInfo) {
    return null;
  }

  /**
   * 合并Pull/Merge Request，合并方式使用平台默认
   */
  default GitPullRequest mergePullRequest(Integer number, String commitTitle, String commitMessage,
      GitAccessInfo accessInfo) {
    return null;
  }

  /**
   * 查询Pull/Merge Request的评审记录
   */
  default List<GitPullRequestReview> listPullRequestReviews(Integer number, GitAccessInfo accessInfo) {
    return Collections.emptyList();
  }

  /**
   * 创建tag
   */
  default void createTag(String tagName, String ref, GitAccessInfo accessInfo) {
  }

  /**
   * 仓库全名 owner/repo（统一小写）
   */
  default String getRepositoryFullName(GitAccessInfo accessInfo) {
    return "";
  }
}
