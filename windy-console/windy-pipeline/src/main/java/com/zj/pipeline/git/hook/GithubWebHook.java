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
public class GithubWebHook extends AbstractWebhook {

    private static final String HEADER_EVENT = "X-GitHub-Event";
    private static final String HEADER_DELIVERY = "X-GitHub-Delivery";

    protected GithubWebHook(GitRepositoryResolver repositoryResolver, PipelineService pipelineService,
                            IBindBranchQueryRepository gitBindRepository,
                            ISystemConfigQueryRepository systemConfigRepository,
                            ObjectProvider<IGitPrEventHandler> prEventHandlerProvider) {
        super(repositoryResolver, pipelineService, gitBindRepository, systemConfigRepository,
            prEventHandlerProvider);
    }

    @Override
    public String platform() {
        return PlatformEnum.github.name();
    }

    @Override
    public GitWebhookEvent analyzeData(String rawBody, HttpServletRequest request) {
        if (!WebhookSignatureVerifier.verifyGithub(rawBody, request, getPushSecret())) {
            log.warn("github webhook signature verification failed");
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
        }
        JsonNode root = ContractJson.readTree(rawBody);
        if (Objects.isNull(root)) {
            return null;
        }
        String eventName = request.getHeader(HEADER_EVENT);
        String deliveryId = request.getHeader(HEADER_DELIVERY);
        String repoFullName = GitRepositoryIdentity.normalizeFullName(
            GitWebhookJson.text(root, "repository", "full_name"));
        String repoUrl = GitWebhookJson.firstNonBlank(GitWebhookJson.text(root, "repository", "clone_url"),
            GitWebhookJson.text(root, "repository", "git_url"),
            GitWebhookJson.text(root, "repository", "html_url"));
        String repoName = GitWebhookJson.text(root, "repository", "name");
        String operator = GitWebhookJson.text(root, "sender", "login");

        if ("push".equalsIgnoreCase(eventName)) {
            return parsePush(root, deliveryId, repoFullName, repoUrl, repoName, operator);
        }
        if ("pull_request".equalsIgnoreCase(eventName)) {
            return parsePullRequest(root, deliveryId, repoFullName, repoUrl, repoName, operator);
        }
        if ("pull_request_review".equalsIgnoreCase(eventName)) {
            return parsePullRequestReview(root, deliveryId, repoFullName, repoUrl, repoName, operator);
        }
        log.debug("ignore github webhook event={} delivery={}", eventName, deliveryId);
        return null;
    }

    private GitWebhookEvent parsePush(JsonNode root, String deliveryId, String repoFullName,
        String repoUrl, String repoName, String operator) {
        if (Boolean.TRUE.equals(GitWebhookJson.boolValue(root, "deleted"))) {
            return null;
        }
        JsonNode commits = root.path("commits");
        if (commits.isMissingNode() || !commits.isArray() || commits.size() == 0) {
            log.info("can not find github commit event, not handle current web hook");
            return null;
        }
        String branch = getBranchFromHookData(GitWebhookJson.text(root, "ref"));
        if (StringUtils.isBlank(branch)) {
            return null;
        }
        return GitWebhookEvent.builder()
            .platform(platform())
            .gitType(GitType.Github.name())
            .deliveryId(deliveryId)
            .eventType(GitEventType.PUSH.getType())
            .action("push")
            .repository(repoUrl)
            .repoUrl(repoUrl)
            .repoFullName(repoFullName)
            .repoName(repoName)
            .branch(branch)
            .headSha(GitWebhookJson.text(root, "after"))
            .operator(operator)
            .build();
    }

    private GitWebhookEvent parsePullRequest(JsonNode root, String deliveryId, String repoFullName,
        String repoUrl, String repoName, String operator) {
        JsonNode pr = root.path("pull_request");
        if (pr.isMissingNode() || pr.isNull()) {
            return null;
        }
        String rawAction = GitWebhookJson.normalizeAction(GitWebhookJson.text(root, "action"));
        boolean merged = Boolean.TRUE.equals(GitWebhookJson.boolValue(pr, "merged"));
        GitPrAction action;
        switch (rawAction) {
            case "opened":
                action = GitPrAction.OPENED;
                break;
            case "reopened":
                action = GitPrAction.REOPENED;
                break;
            case "synchronize":
                action = GitPrAction.SYNCHRONIZED;
                break;
            case "edited":
            case "ready_for_review":
            case "converted_to_draft":
                action = GitPrAction.UPDATED;
                break;
            case "closed":
                action = merged ? GitPrAction.MERGED : GitPrAction.CLOSED;
                break;
            default:
                log.debug("ignore github pull_request action={}", rawAction);
                return null;
        }
        return buildPullRequestEvent(pr, GitEventType.PULL_REQUEST, action, deliveryId, repoFullName,
            repoUrl, repoName, operator);
    }

    private GitWebhookEvent parsePullRequestReview(JsonNode root, String deliveryId, String repoFullName,
        String repoUrl, String repoName, String operator) {
        JsonNode pr = root.path("pull_request");
        JsonNode review = root.path("review");
        if (pr.isMissingNode() || pr.isNull() || review.isMissingNode() || review.isNull()) {
            return null;
        }
        String rawAction = GitWebhookJson.normalizeAction(GitWebhookJson.text(root, "action"));
        GitPrAction action = "dismissed".equals(rawAction) ? GitPrAction.REVIEW_DISMISSED
            : GitPrAction.REVIEW_SUBMITTED;
        GitWebhookEvent event = buildPullRequestEvent(pr, GitEventType.PULL_REQUEST_REVIEW, action,
            deliveryId, repoFullName, repoUrl, repoName, operator);
        event.setReviewer(GitWebhookJson.text(review, "user", "login"));
        String reviewState = GitWebhookJson.normalizeReviewState(GitWebhookJson.text(review, "state"));
        if (action == GitPrAction.REVIEW_DISMISSED) {
            reviewState = "DISMISSED";
        }
        event.setReviewState(reviewState);
        return event;
    }

    private GitWebhookEvent buildPullRequestEvent(JsonNode pr, GitEventType eventType, GitPrAction action,
        String deliveryId, String repoFullName, String repoUrl, String repoName, String operator) {
        JsonNode head = pr.path("head");
        JsonNode base = pr.path("base");
        boolean merged = Boolean.TRUE.equals(GitWebhookJson.boolValue(pr, "merged"));
        String rawState = GitWebhookJson.text(pr, "state");
        Boolean draft = GitWebhookJson.boolValue(pr, "draft");
        return GitWebhookEvent.builder()
            .platform(platform())
            .gitType(GitType.Github.name())
            .deliveryId(deliveryId)
            .eventType(eventType.getType())
            .action(action.name())
            .repository(repoUrl)
            .repoUrl(repoUrl)
            .repoFullName(repoFullName)
            .repoName(repoName)
            .branch(GitWebhookJson.text(head, "ref"))
            .targetBranch(GitWebhookJson.text(base, "ref"))
            .prNumber(GitWebhookJson.intValue(pr, "number"))
            .prTitle(GitWebhookJson.text(pr, "title"))
            .prDescription(GitWebhookJson.text(pr, "body"))
            .prState(GitWebhookJson.normalizePrState(rawState, merged))
            .prUrl(GitWebhookJson.text(pr, "html_url"))
            .prAuthor(GitWebhookJson.text(pr, "user", "login"))
            .draft(Boolean.TRUE.equals(draft))
            .headSha(GitWebhookJson.text(head, "sha"))
            .mergeCommitSha(GitWebhookJson.text(pr, "merge_commit_sha"))
            .merged(merged)
            .operator(operator)
            .build();
    }
}
