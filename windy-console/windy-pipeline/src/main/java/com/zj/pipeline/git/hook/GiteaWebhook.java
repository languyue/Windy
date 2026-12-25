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
import java.util.Locale;
import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
@Slf4j
@Component
public class GiteaWebhook extends AbstractWebhook {

  private static final String HEADER_EVENT = "X-Gitea-Event";
  private static final String HEADER_DELIVERY = "X-Gitea-Delivery";

  public GiteaWebhook(GitRepositoryResolver repositoryResolver, PipelineService pipelineService,
                      IBindBranchQueryRepository gitBindRepository,
                      ISystemConfigQueryRepository systemConfigRepository,
                      ObjectProvider<IGitPrEventHandler> prEventHandlerProvider) {
    super(repositoryResolver, pipelineService, gitBindRepository, systemConfigRepository,
        prEventHandlerProvider);
  }

  @Override
  public String platform() {
    return PlatformEnum.gitea.name();
  }

  @Override
  public GitWebhookEvent analyzeData(String rawBody, HttpServletRequest request) {
    if (!WebhookSignatureVerifier.verifyGitea(rawBody, request, getPushSecret())) {
      log.warn("gitea webhook signature verification failed");
      throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
    }
    JsonNode root = ContractJson.readTree(rawBody);
    if (Objects.isNull(root)) {
      return null;
    }
    JsonNode repository = root.path("repository");
    if (repository.isMissingNode() || repository.isNull()) {
      return null;
    }
    String eventName = GitWebhookJson.normalizeAction(request.getHeader(HEADER_EVENT));
    if (StringUtils.isBlank(eventName) && root.has("ref")) {
      eventName = "push";
    }
    String deliveryId = request.getHeader(HEADER_DELIVERY);
    String repoName = GitWebhookJson.text(repository, "name");
    String owner = GitWebhookJson.firstNonBlank(GitWebhookJson.text(repository, "owner", "login"),
        GitWebhookJson.text(repository, "owner", "username"),
        GitWebhookJson.text(repository, "owner", "name"));
    String fallbackFullName = StringUtils.isNotBlank(owner) && StringUtils.isNotBlank(repoName)
        ? owner + "/" + repoName : null;
    String repoFullName = GitRepositoryIdentity.normalizeFullName(GitWebhookJson.firstNonBlank(
        GitWebhookJson.text(repository, "full_name"), fallbackFullName));
    String repoUrl = GitWebhookJson.firstNonBlank(GitWebhookJson.text(repository, "clone_url"),
        GitWebhookJson.text(repository, "html_url"));
    String operator = GitWebhookJson.firstNonBlank(GitWebhookJson.text(root, "sender", "login"),
        GitWebhookJson.text(root, "sender", "username"), GitWebhookJson.text(root, "pusher", "login"),
        GitWebhookJson.text(root, "pusher", "username"));

    if ("push".equals(eventName)) {
      return parsePush(root, deliveryId, repoFullName, repoUrl, repoName, operator);
    }
    if ("pull_request".equals(eventName) || "pull_request_sync".equals(eventName)) {
      return parsePullRequest(root, eventName, deliveryId, repoFullName, repoUrl, repoName, operator);
    }
    if ("pull_request_review".equals(eventName) || "pull_request_approved".equals(eventName)
        || "pull_request_rejected".equals(eventName)) {
      return parsePullRequestReview(root, eventName, deliveryId, repoFullName, repoUrl, repoName,
          operator);
    }
    log.debug("ignore gitea webhook event={} delivery={}", eventName, deliveryId);
    return null;
  }

  private GitWebhookEvent parsePush(JsonNode root, String deliveryId, String repoFullName,
      String repoUrl, String repoName, String operator) {
    if (Boolean.TRUE.equals(GitWebhookJson.boolValue(root, "deleted"))
        || GitWebhookJson.isZeroSha(GitWebhookJson.text(root, "after"))) {
      return null;
    }
    String branch = getBranchFromHookData(GitWebhookJson.text(root, "ref"));
    if (StringUtils.isBlank(branch)) {
      return null;
    }
    log.info("get repository name={} branch name={}", repoName, branch);
    return GitWebhookEvent.builder()
        .platform(platform())
        .gitType(GitType.Gitea.name())
        .deliveryId(deliveryId)
        .eventType(GitEventType.PUSH.getType())
        .action("push")
        .repository(GitWebhookJson.firstNonBlank(repoUrl, repoName))
        .repoUrl(repoUrl)
        .repoFullName(repoFullName)
        .repoName(repoName)
        .branch(branch)
        .headSha(GitWebhookJson.text(root, "after"))
        .operator(operator)
        .build();
  }

  private GitWebhookEvent parsePullRequest(JsonNode root, String eventName, String deliveryId,
      String repoFullName, String repoUrl, String repoName, String operator) {
    JsonNode pr = root.path("pull_request");
    if (pr.isMissingNode() || pr.isNull()) {
      return null;
    }
    String rawAction = GitWebhookJson.normalizeAction(GitWebhookJson.text(root, "action"));
    if (StringUtils.isBlank(rawAction) && "pull_request_sync".equals(eventName)) {
      rawAction = "synchronized";
    }
    boolean merged = Boolean.TRUE.equals(GitWebhookJson.boolValue(pr, "merged"));
    GitPrAction action;
    switch (rawAction) {
      case "opened":
        action = GitPrAction.OPENED;
        break;
      case "reopened":
        action = GitPrAction.REOPENED;
        break;
      case "synchronized":
      case "synchronize":
      case "sync":
        action = GitPrAction.SYNCHRONIZED;
        break;
      case "edited":
        action = GitPrAction.UPDATED;
        break;
      case "closed":
        action = merged ? GitPrAction.MERGED : GitPrAction.CLOSED;
        break;
      default:
        log.debug("ignore gitea pull_request action={}", rawAction);
        return null;
    }
    return buildPullRequestEvent(pr, root, GitEventType.PULL_REQUEST, action, deliveryId, repoFullName,
        repoUrl, repoName, operator);
  }

  private GitWebhookEvent parsePullRequestReview(JsonNode root, String eventName, String deliveryId,
      String repoFullName, String repoUrl, String repoName, String operator) {
    JsonNode pr = root.path("pull_request");
    JsonNode review = root.path("review");
    if (pr.isMissingNode() || pr.isNull()) {
      return null;
    }
    String rawAction = GitWebhookJson.normalizeAction(GitWebhookJson.text(root, "action"));
    boolean dismissed = "dismissed".equals(rawAction)
        || Boolean.TRUE.equals(GitWebhookJson.boolValue(review, "dismissed"));
    GitPrAction action = dismissed ? GitPrAction.REVIEW_DISMISSED : GitPrAction.REVIEW_SUBMITTED;
    GitWebhookEvent event = buildPullRequestEvent(pr, root, GitEventType.PULL_REQUEST_REVIEW, action,
        deliveryId, repoFullName, repoUrl, repoName, operator);
    String reviewer = GitWebhookJson.firstNonBlank(GitWebhookJson.text(review, "user", "login"),
        GitWebhookJson.text(review, "reviewer", "login"), operator);
    event.setReviewer(reviewer);
    String state = GitWebhookJson.normalizeReviewState(GitWebhookJson.text(review, "state"));
    if (StringUtils.isBlank(state)) {
      if ("pull_request_approved".equals(eventName)) {
        state = "APPROVED";
      } else if ("pull_request_rejected".equals(eventName)) {
        state = "CHANGES_REQUESTED";
      }
    }
    if (dismissed) {
      state = "DISMISSED";
    }
    event.setReviewState(state);
    return event;
  }

  private GitWebhookEvent buildPullRequestEvent(JsonNode pr, JsonNode root, GitEventType eventType,
      GitPrAction action, String deliveryId, String repoFullName, String repoUrl, String repoName,
      String operator) {
    JsonNode head = pr.path("head");
    JsonNode base = pr.path("base");
    boolean merged = Boolean.TRUE.equals(GitWebhookJson.boolValue(pr, "merged"));
    String rawState = GitWebhookJson.text(pr, "state");
    Integer number = GitWebhookJson.intValue(pr, "number");
    if (Objects.isNull(number)) {
      number = GitWebhookJson.intValue(root, "number");
    }
    String title = GitWebhookJson.text(pr, "title");
    boolean draft = Boolean.TRUE.equals(GitWebhookJson.boolValue(pr, "draft"))
        || (StringUtils.isNotBlank(title) && title.toUpperCase(Locale.ROOT).startsWith("WIP:"));
    return GitWebhookEvent.builder()
        .platform(platform())
        .gitType(GitType.Gitea.name())
        .deliveryId(deliveryId)
        .eventType(eventType.getType())
        .action(action.name())
        .repository(GitWebhookJson.firstNonBlank(repoUrl, repoName))
        .repoUrl(repoUrl)
        .repoFullName(repoFullName)
        .repoName(repoName)
        .branch(GitWebhookJson.text(head, "ref"))
        .targetBranch(GitWebhookJson.text(base, "ref"))
        .prNumber(number)
        .prTitle(title)
        .prDescription(GitWebhookJson.text(pr, "body"))
        .prState(GitWebhookJson.normalizePrState(rawState, merged))
        .prUrl(GitWebhookJson.text(pr, "html_url"))
        .prAuthor(GitWebhookJson.text(pr, "user", "login"))
        .draft(draft)
        .headSha(GitWebhookJson.text(head, "sha"))
        .mergeCommitSha(GitWebhookJson.firstNonBlank(GitWebhookJson.text(pr, "merge_commit_sha"),
            GitWebhookJson.text(pr, "merged_commit_sha")))
        .merged(merged)
        .operator(operator)
        .build();
  }
}
