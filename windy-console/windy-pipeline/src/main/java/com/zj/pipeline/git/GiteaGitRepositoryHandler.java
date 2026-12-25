package com.zj.pipeline.git;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.common.enums.GitType;
import com.zj.contract.interaction.git.CommitMessage;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.GitPullRequest;
import com.zj.contract.interaction.git.GitPullRequestCreate;
import com.zj.contract.interaction.git.GitPullRequestReview;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.pipeline.entity.vo.BranchInfo;
import com.zj.pipeline.entity.vo.CreateBranchVo;
import com.zj.pipeline.entity.vo.GiteaRepositoryVo;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Response;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/3/10
 */
@Slf4j
@Service
public class GiteaGitRepositoryHandler implements IGitRepositoryHandler {

  private final GitRequestProxy gitRequestProxy;

  public GiteaGitRepositoryHandler(GitRequestProxy gitRequestProxy) {
    this.gitRequestProxy = gitRequestProxy;
  }

  private Map<String, String> getTokenHeader(GitAccessInfo gitAccessInfo) {
    Map<String, String> header = new HashMap<>();
    String accessToken = gitAccessInfo.getAccessToken();
    header.put("Authorization", "token " + accessToken);
    header.put("Private-Token", accessToken);
    return header;
  }

  @Override
  public String gitType() {
    return GitType.Gitea.name();
  }

  @Override
  public void createBranch(String branchName, GitAccessInfo accessInfo) {
    CreateBranchVo createBranchVO = new CreateBranchVo();
    createBranchVO.setBranchName(branchName);
    String url = repoUrl(accessInfo) + "/branches";
    String result = gitRequestProxy.post(url, ContractJson.write(createBranchVO), getTokenHeader(accessInfo));
    log.info("gitea create branch result = {}", result);
    BranchInfo branchInfo = ContractJson.read(result, BranchInfo.class);
    if (Objects.isNull(branchInfo) || !Objects.equals(branchInfo.getName(), branchName)) {
      throw new ApiException(ErrorCode.CREATE_BRANCH_ERROR);
    }
  }

  @Override
  public void deleteBranch(String branchName, GitAccessInfo accessInfo) {
    String url = repoUrl(accessInfo) + "/branches/" + encodePathSegment(branchName);
    String result = gitRequestProxy.delete(url, getTokenHeader(accessInfo));
    log.info("gitea delete branch result = {}", result);
  }

  @Override
  public void checkRepository(GitAccessInfo accessInfo) {
    String result = gitRequestProxy.get(accessInfo.getGitDomain() + "/api/v1/user/repos?limit=50",
        getTokenHeader(accessInfo));
    log.info("query repository result ={}", result);
    List<GiteaRepositoryVo> repositories = ContractJson.readList(result, GiteaRepositoryVo.class);
    if (CollectionUtils.isEmpty(repositories)) {
      throw new ApiException(ErrorCode.REPO_NOT_EXIST);
    }

    String serviceName = accessInfo.getGitServiceName();
    Optional<GiteaRepositoryVo> optional = repositories.stream()
        .filter(repo -> Objects.equals(repo.getName(), serviceName)
            || (StringUtils.isNotBlank(repo.getFullName())
            && repo.getFullName().toLowerCase(Locale.ROOT).endsWith("/" + serviceName.toLowerCase(Locale.ROOT))))
        .findAny();
    if (!optional.isPresent()) {
      throw new ApiException(ErrorCode.USER_NO_PERMISSION);
    }

    boolean permission = optional.get().getPermissions().checkPermission();
    if (!permission) {
      throw new ApiException(ErrorCode.GIT_NO_PERMISSION);
    }
  }

  @Override
  public List<String> listBranch(GitAccessInfo accessInfo) {
    String url = repoUrl(accessInfo) + "/branches?limit=100";
    String result = gitRequestProxy.get(url, getTokenHeader(accessInfo));
    List<BranchInfo> branches = ContractJson.readList(result, BranchInfo.class);
    if (CollectionUtils.isEmpty(branches)) {
      return Collections.emptyList();
    }

    log.info("get list={}", result);
    return branches.stream().map(BranchInfo::getName)
        .filter(branch -> !branch.startsWith("temp_"))
        .collect(Collectors.toList());
  }

  @Override
  public List<CommitMessage> getBranchCommits(String branch, GitAccessInfo accessInfo) {
    if (StringUtils.isBlank(branch)) {
      return Collections.emptyList();
    }
    String url = repoUrl(accessInfo) + "/commits?sha=" + encodeQuery(branch) + "&limit=20";
    String result = gitRequestProxy.get(url, getTokenHeader(accessInfo));
    JsonNode nodes = ContractJson.readTree(result);
    if (Objects.isNull(nodes) || !nodes.isArray()) {
      return Collections.emptyList();
    }
    List<CommitMessage> commits = new ArrayList<>();
    for (JsonNode node : nodes) {
      String sha = text(node, "sha");
      JsonNode commitNode = node.path("commit");
      CommitMessage commit = new CommitMessage();
      commit.setCommitId(sha);
      commit.setShortId(sha != null && sha.length() > 7 ? sha.substring(0, 7) : sha);
      commit.setMessage(text(commitNode, "message"));
      commit.setCommitUser(text(commitNode.path("author"), "name"));
      commit.setCommitTime(parseTime(text(commitNode.path("author"), "date")));
      commits.add(commit);
    }
    return commits;
  }

  @Override
  public GitPullRequest createPullRequest(GitPullRequestCreate create, GitAccessInfo accessInfo) {
    Map<String, Object> body = new LinkedHashMap<>();
    String title = create.getTitle();
    if (Boolean.TRUE.equals(create.getDraft()) && StringUtils.isNotBlank(title)
        && !title.toUpperCase(Locale.ROOT).startsWith("WIP:")) {
      title = "WIP: " + title;
    }
    body.put("title", title);
    body.put("head", create.getSourceBranch());
    body.put("base", create.getTargetBranch());
    body.put("body", Objects.toString(create.getDescription(), ""));
    String result = gitRequestProxy.post(repoUrl(accessInfo) + "/pulls", ContractJson.write(body),
        getTokenHeader(accessInfo));
    return parsePullRequest(ContractJson.readTree(result), accessInfo);
  }

  @Override
  public GitPullRequest getPullRequest(Integer number, GitAccessInfo accessInfo) {
    String result = gitRequestProxy.get(repoUrl(accessInfo) + "/pulls/" + number, getTokenHeader(accessInfo));
    return parsePullRequest(ContractJson.readTree(result), accessInfo);
  }

  @Override
  public GitPullRequest findOpenPullRequest(String sourceBranch, GitAccessInfo accessInfo) {
    String url = repoUrl(accessInfo) + "/pulls?state=open&limit=50&page=1";
    String result = gitRequestProxy.get(url, getTokenHeader(accessInfo));
    JsonNode nodes = ContractJson.readTree(result);
    if (Objects.isNull(nodes) || !nodes.isArray()) {
      return null;
    }
    for (JsonNode node : nodes) {
      String headRef = text(node.path("head"), "ref");
      if (Objects.equals(sourceBranch, headRef)) {
        return parsePullRequest(node, accessInfo);
      }
    }
    return null;
  }

  @Override
  public GitPullRequest closePullRequest(Integer number, GitAccessInfo accessInfo) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("state", "closed");
    String result = gitRequestProxy.patch(repoUrl(accessInfo) + "/pulls/" + number, ContractJson.write(body),
        getTokenHeader(accessInfo));
    return parsePullRequest(ContractJson.readTree(result), accessInfo);
  }

  @Override
  public GitPullRequest mergePullRequest(Integer number, String commitTitle, String commitMessage,
      GitAccessInfo accessInfo) {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("Do", "merge");
    if (StringUtils.isNotBlank(commitTitle)) {
      body.put("MergeTitleField", commitTitle);
    }
    if (StringUtils.isNotBlank(commitMessage)) {
      body.put("MergeMessageField", commitMessage);
    }
    String result = gitRequestProxy.post(repoUrl(accessInfo) + "/pulls/" + number + "/merge",
        ContractJson.write(body), getTokenHeader(accessInfo));
    GitPullRequest pullRequest = null;
    try {
      pullRequest = getPullRequest(number, accessInfo);
    } catch (Exception e) {
      log.info("query gitea merged pull request error, number={}", number, e);
    }
    if (Objects.isNull(pullRequest)) {
      pullRequest = new GitPullRequest();
      pullRequest.setNumber(number);
      JsonNode mergedNode = ContractJson.readTree(result);
      if (mergedNode != null) {
        pullRequest.setMergeCommitSha(firstNonBlank(text(mergedNode, "merge_commit_sha"),
            text(mergedNode, "merged_commit_sha")));
      }
    }
    pullRequest.setState(GitPullRequest.STATE_MERGED);
    pullRequest.setMerged(true);
    return pullRequest;
  }

  @Override
  public List<GitPullRequestReview> listPullRequestReviews(Integer number, GitAccessInfo accessInfo) {
    String url = repoUrl(accessInfo) + "/pulls/" + number + "/reviews?limit=50";
    String result = gitRequestProxy.get(url, getTokenHeader(accessInfo));
    JsonNode nodes = ContractJson.readTree(result);
    if (Objects.isNull(nodes) || !nodes.isArray()) {
      return Collections.emptyList();
    }
    List<GitPullRequestReview> reviews = new ArrayList<>();
    for (JsonNode node : nodes) {
      GitPullRequestReview review = new GitPullRequestReview();
      review.setReviewer(text(node.path("user"), "login"));
      review.setState(normalizeReviewState(text(node, "state")));
      review.setSubmittedAt(parseTime(text(node, "submitted_at")));
      review.setBody(text(node, "body"));
      if (StringUtils.isNotBlank(review.getReviewer())) {
        reviews.add(review);
      }
    }
    return reviews;
  }

  @Override
  public void createTag(String tagName, String ref, GitAccessInfo accessInfo) {
    String existingUrl = repoUrl(accessInfo) + "/tags/" + encodePathSegment(tagName);
    try (Response response = gitRequestProxy.getWithResponse(existingUrl, getTokenHeader(accessInfo))) {
      if (response.isSuccessful()) {
        return;
      }
    }
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("tag_name", tagName);
    body.put("message", "Created by Windy");
    body.put("target", ref);
    String result = gitRequestProxy.post(repoUrl(accessInfo) + "/tags", ContractJson.write(body),
        getTokenHeader(accessInfo));
    log.info("create gitea tag={} result={}", tagName, result);
  }

  @Override
  public String getRepositoryFullName(GitAccessInfo accessInfo) {
    return GitRepositoryIdentity.normalizeFullName(accessInfo.getOwner() + "/" + accessInfo.getGitServiceName());
  }

  private String repoUrl(GitAccessInfo accessInfo) {
    return accessInfo.getGitDomain() + String.format("/api/v1/repos/%s/%s", accessInfo.getOwner(),
        accessInfo.getGitServiceName());
  }

  private GitPullRequest parsePullRequest(JsonNode node, GitAccessInfo accessInfo) {
    if (Objects.isNull(node) || node.isMissingNode() || node.isNull()) {
      return null;
    }
    JsonNode head = node.path("head");
    JsonNode base = node.path("base");
    boolean merged = Boolean.TRUE.equals(boolValue(node, "merged"));
    String rawState = text(node, "state");
    GitPullRequest pullRequest = new GitPullRequest();
    pullRequest.setNumber(firstNonNull(intValue(node, "number"), intValue(node, "index")));
    pullRequest.setTitle(text(node, "title"));
    pullRequest.setDescription(text(node, "body"));
    pullRequest.setSourceBranch(text(head, "ref"));
    pullRequest.setTargetBranch(text(base, "ref"));
    pullRequest.setRepoFullName(getRepositoryFullName(accessInfo));
    pullRequest.setAuthor(text(node.path("user"), "login"));
    pullRequest.setWebUrl(text(node, "html_url"));
    pullRequest.setState(normalizePrState(rawState, merged));
    pullRequest.setDraft(Boolean.TRUE.equals(boolValue(node, "draft"))
        || (StringUtils.isNotBlank(pullRequest.getTitle())
        && pullRequest.getTitle().toUpperCase(Locale.ROOT).startsWith("WIP:")));
    pullRequest.setHeadSha(text(head, "sha"));
    pullRequest.setMergeCommitSha(firstNonBlank(text(node, "merge_commit_sha"),
        text(node, "merged_commit_sha")));
    pullRequest.setMerged(merged);
    pullRequest.setMergedBy(text(node.path("merged_by"), "login"));
    pullRequest.setMergedTime(parseTime(text(node, "merged_at")));
    pullRequest.setClosedTime(parseTime(text(node, "closed_at")));
    pullRequest.setCreateTime(parseTime(text(node, "created_at")));
    pullRequest.setUpdateTime(parseTime(text(node, "updated_at")));
    return pullRequest;
  }

  private static String normalizePrState(String rawState, boolean merged) {
    if (merged) {
      return GitPullRequest.STATE_MERGED;
    }
    String state = rawState == null ? "" : rawState.trim().toLowerCase(Locale.ROOT);
    if ("open".equals(state) || "opened".equals(state)) {
      return GitPullRequest.STATE_OPEN;
    }
    if ("closed".equals(state)) {
      return GitPullRequest.STATE_CLOSED;
    }
    if ("merged".equals(state)) {
      return GitPullRequest.STATE_MERGED;
    }
    return state.isEmpty() ? GitPullRequest.STATE_OPEN : state.toUpperCase(Locale.ROOT);
  }

  private static String normalizeReviewState(String rawState) {
    if (rawState == null) {
      return null;
    }
    String state = rawState.trim().toUpperCase(Locale.ROOT);
    if ("REQUEST_CHANGES".equals(state) || "REJECTED".equals(state) || "REQUEST_CHANGES_REQUESTED".equals(state)) {
      return GitPullRequestReview.STATE_CHANGES_REQUESTED;
    }
    if ("COMMENT".equals(state)) {
      return GitPullRequestReview.STATE_COMMENTED;
    }
    if ("REQUEST_REVIEW".equals(state)) {
      return GitPullRequestReview.STATE_PENDING;
    }
    return state;
  }

  private static String text(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.path(field);
    return value.isMissingNode() || value.isNull() ? null : value.asText();
  }

  private static Integer intValue(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    return value.isNumber() ? value.asInt() : null;
  }

  private static Boolean boolValue(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    return value.asBoolean(false);
  }

  private static Integer firstNonNull(Integer first, Integer second) {
    return Objects.nonNull(first) ? first : second;
  }

  private static String firstNonBlank(String... values) {
    if (values == null) {
      return null;
    }
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }

  private static Long parseTime(String value) {
    if (StringUtils.isBlank(value)) {
      return null;
    }
    try {
      return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli();
    } catch (Exception ignored) {
      try {
        return Instant.parse(value).toEpochMilli();
      } catch (Exception ignoredAgain) {
        return null;
      }
    }
  }

  private static String encodeQuery(String value) {
    try {
      return URLEncoder.encode(value == null ? "" : value, "UTF-8").replace("+", "%20");
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }

  private static String encodePathSegment(String value) {
    try {
      return URLEncoder.encode(value == null ? "" : value, "UTF-8").replace("+", "%20");
    } catch (UnsupportedEncodingException e) {
      throw new IllegalStateException(e);
    }
  }
}
