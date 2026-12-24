package com.zj.pipeline.git.hook;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.common.enums.GitType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.pipeline.entity.enums.GitEventType;
import com.zj.pipeline.entity.enums.PlatformEnum;
import com.zj.pipeline.git.GitRepositoryIdentity;
import com.zj.pipeline.git.GitRepositoryResolver;
import com.zj.pipeline.service.PipelineService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
@Slf4j
@Component
public class GitlabWebhook extends AbstractWebhook {

  public static final String PUSH_EVENT_NAME = "push";

  public GitlabWebhook(GitRepositoryResolver repositoryResolver, PipelineService pipelineService,
                       IBindBranchQueryRepository gitBindRepository,
                       ISystemConfigQueryRepository systemConfigRepository,
                       ObjectProvider<IGitPrEventHandler> prEventHandlerProvider) {
    super(repositoryResolver, pipelineService, gitBindRepository, systemConfigRepository,
        prEventHandlerProvider);
  }

  @Override
  public GitWebhookEvent analyzeData(String rawBody, HttpServletRequest request) {
    if (!WebhookSignatureVerifier.verifyGitlab(rawBody, request, getPushSecret())) {
      log.warn("gitlab webhook signature verification failed");
      throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
    }
    JsonNode root = ContractJson.readTree(rawBody);
    if (Objects.isNull(root)) {
      return null;
    }
    String deliveryId = GitWebhookJson.firstNonBlank(request.getHeader("webhook-id"),
        request.getHeader("X-Gitlab-Event-UUID"), request.getHeader("X-Gitlab-Webhook-UUID"));
    String objectKind = GitWebhookJson.text(root, "object_kind");
    JsonNode project = root.path("project");
    String repoUrl = GitWebhookJson.firstNonBlank(GitWebhookJson.text(project, "git_http_url"),
        GitWebhookJson.text(project, "web_url"));
    String repoFullName = GitRepositoryIdentity.normalizeFullName(GitWebhookJson.firstNonBlank(
        GitWebhookJson.text(project, "path_with_namespace"),
        GitRepositoryIdentity.fullNameFromUrl(repoUrl)));
    String repoName = GitWebhookJson.text(project, "name");
    String operator = GitWebhookJson.firstNonBlank(GitWebhookJson.text(root, "user_username"),
        GitWebhookJson.text(root, "user_name"), GitWebhookJson.text(root, "user", "username"));

    if (PUSH_EVENT_NAME.equalsIgnoreCase(objectKind)) {
      return parsePush(root, deliveryId, repoFullName, repoUrl, repoName, operator);
    }
    if ("merge_request".equalsIgnoreCase(objectKind)) {
      return parseMergeRequest(root, deliveryId, repoFullName, repoUrl, repoName, operator);
    }
    log.debug("ignore gitlab webhook object_kind={} delivery={}", objectKind, deliveryId);
    return null;
  }

  private GitWebhookEvent parsePush(JsonNode root, String deliveryId, String repoFullName,
      String repoUrl, String repoName, String operator) {
    String after = GitWebhookJson.text(root, "after");
    if (GitWebhookJson.isZeroSha(after)) {
      return null;
    }
    String branch = getBranchFromHookData(GitWebhookJson.text(root, "ref"));
    if (StringUtils.isBlank(branch)) {
      return null;
    }
    log.info("get repository name={} branch name={}", repoName, branch);
    return GitWebhookEvent.builder()
        .platform(platform())
        .gitType(GitType.Gitlab.name())
        .deliveryId(deliveryId)
        .eventType(GitEventType.PUSH.getType())
        .action("push")
        .repository(repoUrl)
        .repoUrl(repoUrl)
        .repoFullName(repoFullName)
        .repoName(repoName)
        .branch(branch)
        .headSha(after)
        .operator(operator)
        .build();
  }

  private GitWebhookEvent parseMergeRequest(JsonNode root, String deliveryId, String repoFullName,
      String repoUrl, String repoName, String operator) {
    JsonNode attrs = root.path("object_attributes");
    if (attrs.isMissingNode() || attrs.isNull()) {
      return null;
    }
    String rawAction = GitWebhookJson.normalizeAction(GitWebhookJson.text(attrs, "action"));
    String rawState = GitWebhookJson.text(attrs, "state");
    boolean merged = "merged".equalsIgnoreCase(rawState) || "merge".equals(rawAction);
    boolean draft = Boolean.TRUE.equals(GitWebhookJson.boolValue(attrs, "draft"))
        || Boolean.TRUE.equals(GitWebhookJson.boolValue(attrs, "work_in_progress"));
    String actor = GitWebhookJson.firstNonBlank(GitWebhookJson.text(root, "user", "username"), operator);
    GitEventType eventType = GitEventType.PULL_REQUEST;
    GitPrAction action;
    String reviewer = null;
    String reviewState = null;
    switch (rawAction) {
      case "open":
        action = GitPrAction.OPENED;
        break;
      case "close":
        action = merged ? GitPrAction.MERGED : GitPrAction.CLOSED;
        break;
      case "reopen":
        action = GitPrAction.REOPENED;
        break;
      case "update":
        action = GitPrAction.UPDATED;
        break;
      case "merge":
        action = GitPrAction.MERGED;
        break;
      case "approved":
        eventType = GitEventType.PULL_REQUEST_REVIEW;
        action = GitPrAction.REVIEW_SUBMITTED;
        reviewer = actor;
        reviewState = "APPROVED";
        break;
      case "unapproved":
        eventType = GitEventType.PULL_REQUEST_REVIEW;
        action = GitPrAction.REVIEW_DISMISSED;
        reviewer = actor;
        reviewState = "DISMISSED";
        break;
      default:
        log.debug("ignore gitlab merge_request action={}", rawAction);
        return null;
    }
    return GitWebhookEvent.builder()
        .platform(platform())
        .gitType(GitType.Gitlab.name())
        .deliveryId(deliveryId)
        .eventType(eventType.getType())
        .action(action.name())
        .repository(repoUrl)
        .repoUrl(repoUrl)
        .repoFullName(repoFullName)
        .repoName(repoName)
        .branch(GitWebhookJson.text(attrs, "source_branch"))
        .targetBranch(GitWebhookJson.text(attrs, "target_branch"))
        .prNumber(GitWebhookJson.intValue(attrs, "iid"))
        .prTitle(GitWebhookJson.text(attrs, "title"))
        .prDescription(GitWebhookJson.text(attrs, "description"))
        .prState(GitWebhookJson.normalizePrState(rawState, merged))
        .prUrl(GitWebhookJson.text(attrs, "url"))
        .prAuthor(GitWebhookJson.text(attrs, "author", "username"))
        .draft(draft)
        .headSha(GitWebhookJson.text(attrs, "last_commit", "id"))
        .mergeCommitSha(GitWebhookJson.text(attrs, "merge_commit_sha"))
        .merged(merged)
        .reviewer(reviewer)
        .reviewState(reviewState)
        .operator(actor)
        .build();
  }

  @Override
  public String platform() {
    return PlatformEnum.gitlab.name();
  }
}
