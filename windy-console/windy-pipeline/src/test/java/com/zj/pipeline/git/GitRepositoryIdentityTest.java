package com.zj.pipeline.git;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Git 仓库标识归一化规则回归：多协议地址、userinfo、query/fragment、.git 后缀与大小写。
 *
 * @author guyuelan
 */
public class GitRepositoryIdentityTest {

  @Test
  void normalizeFullNameShouldTrimSlashesAndLowercase() {
    assertEquals("", GitRepositoryIdentity.normalizeFullName(null));
    assertEquals("", GitRepositoryIdentity.normalizeFullName("   "));
    assertEquals("owner/repo", GitRepositoryIdentity.normalizeFullName(" /Owner/Repo/ "));
    assertEquals("owner/repo", GitRepositoryIdentity.normalizeFullName("//Owner/Repo//"));
    assertEquals("group/sub/repo", GitRepositoryIdentity.normalizeFullName("Group/Sub/Repo"));
  }

  @Test
  void fullNameFromUrlShouldSupportHttpsAndScpStyle() {
    assertEquals("", GitRepositoryIdentity.fullNameFromUrl(null));
    assertEquals("", GitRepositoryIdentity.fullNameFromUrl("   "));
    assertEquals("owner/repo",
        GitRepositoryIdentity.fullNameFromUrl("https://github.com/Owner/Repo.git"));
    assertEquals("owner/repo",
        GitRepositoryIdentity.fullNameFromUrl("https://github.com/owner/repo/"));
    assertEquals("owner/repo",
        GitRepositoryIdentity.fullNameFromUrl("https://github.com/owner/repo.GIT"));
    assertEquals("group/sub/repo",
        GitRepositoryIdentity.fullNameFromUrl("git@gitlab.com:Group/Sub/Repo.git"));
    assertEquals("owner/repo",
        GitRepositoryIdentity.fullNameFromUrl("ssh://git@github.com/Owner/Repo.git"));
    assertEquals("group/sub/repo", GitRepositoryIdentity.fullNameFromUrl(
        "https://user:pass@gitlab.com/Group/Sub/Repo.git?ref=main#readme"));
  }

  @Test
  void fullNameFromUrlShouldReturnEmptyWhenPathIsMissing() {
    assertEquals("", GitRepositoryIdentity.fullNameFromUrl("https://github.com/"));
    assertEquals("", GitRepositoryIdentity.fullNameFromUrl("https://github.com"));
    assertEquals("repo", GitRepositoryIdentity.fullNameFromUrl("https://github.com/repo.git"));
    assertEquals("repo", GitRepositoryIdentity.fullNameFromUrl("git@github.com:repo.git"));
  }

  @Test
  void normalizeUrlShouldProduceComparableHostPath() {
    assertEquals("", GitRepositoryIdentity.normalizeUrl(null));
    assertEquals("", GitRepositoryIdentity.normalizeUrl("   "));
    assertEquals("github.com/owner/repo",
        GitRepositoryIdentity.normalizeUrl("https://GitHub.com/Owner/Repo.git"));
    assertEquals("github.com/owner/repo",
        GitRepositoryIdentity.normalizeUrl("ssh://git@github.com/owner/repo.git"));
    assertEquals("gitlab.com/group/sub/repo",
        GitRepositoryIdentity.normalizeUrl("git@gitlab.com:Group/Sub/Repo.git"));
    assertEquals("github.com/owner/repo",
        GitRepositoryIdentity.normalizeUrl("https://github.com/owner/repo/?a=1#frag"));
    assertEquals("github.com/owner/repo",
        GitRepositoryIdentity.normalizeUrl("github.com/Owner/Repo.git"));
  }

  @Test
  void repoNameFromUrlShouldReturnLastPathSegment() {
    assertEquals("", GitRepositoryIdentity.repoNameFromUrl(null));
    assertEquals("", GitRepositoryIdentity.repoNameFromUrl("   "));
    assertEquals("repo", GitRepositoryIdentity.repoNameFromUrl("https://github.com/Owner/Repo.git"));
    assertEquals("repo",
        GitRepositoryIdentity.repoNameFromUrl("git@gitlab.com:Group/Sub/Repo.git"));
    assertEquals("repo", GitRepositoryIdentity.repoNameFromUrl("https://github.com/owner/repo/"));
    assertEquals("github.com", GitRepositoryIdentity.repoNameFromUrl("https://github.com/"));
    assertEquals("plain", GitRepositoryIdentity.repoNameFromUrl("plain"));
  }
}
