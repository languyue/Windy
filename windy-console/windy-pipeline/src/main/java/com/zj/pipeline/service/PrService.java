package com.zj.pipeline.service;

import com.zj.common.enums.ExecuteType;
import com.zj.common.enums.GitType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.GitPullRequest;
import com.zj.contract.interaction.git.GitPullRequestCreate;
import com.zj.contract.interaction.git.GitPullRequestReview;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.model.dispatch.StopDispatchResult;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelinePrCommandRepository;
import com.zj.pipeline.entity.dto.PrCreateDto;
import com.zj.pipeline.entity.enums.GitEventType;
import com.zj.pipeline.entity.enums.RelationType;
import com.zj.pipeline.git.GitRepositoryIdentity;
import com.zj.pipeline.git.GitRepositoryResolver;
import com.zj.pipeline.git.RepositoryFactory;
import com.zj.pipeline.git.hook.GitPrAction;
import com.zj.pipeline.git.hook.GitWebhookEvent;
import com.zj.pipeline.git.hook.IGitPrEventHandler;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * PR发布服务：PR记录维护、Git平台CR状态同步、合并与Webhook事件处理。
 * PR审核以Git平台CR为唯一事实来源，Windy只保存同步快照。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PrService implements IGitPrEventHandler {

  private static final String ACTION_CREATE = "CREATE";
  private static final String ACTION_PUSH = "PUSH";
  private static final String ACTION_SYNC = "SYNC";
  private static final String ACTION_MERGE_FAILED = "MERGE_FAILED";
  private static final String ACTION_WINDY_MERGE_PREFIX = "WINDY_MERGE";
  private static final String ACTION_WINDY_MERGE_STARTED = "WINDY_MERGE_STARTED";
  private static final String ACTION_WINDY_MERGED = "WINDY_MERGED";
  private static final String ACTION_CLOSE = "CLOSE";
  private static final String DEFAULT_USER = "Windy用户";
  private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter
      .ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
  private static final DateTimeFormatter TAG_TIME_FORMATTER = DateTimeFormatter
      .ofPattern("yyyyMMddHHmmss").withZone(ZoneId.systemDefault());
  private static final int MAX_PIPELINE_TRIGGER_RETRY = 3;
  private static final long PIPELINE_TRIGGER_RETRY_DELAY_MILLIS = 15_000L;
  private static final String PIPELINE_TRIGGER_FAILED_PREFIX = "PR流水线触发失败";
  private static final ScheduledExecutorService PIPELINE_RETRY_EXECUTOR = Executors
      .newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "pr-pipeline-retry");
        thread.setDaemon(true);
        return thread;
      });

  private final IPipelinePrCommandRepository prRepository;
  private final CodeChangeService codeChangeService;
  private final RepositoryFactory repositoryFactory;
  private final GitRepositoryResolver repositoryResolver;
  private final PipelineService pipelineService;
  private final IPipelineHistoryQueryRepository pipelineHistoryRepository;
  private final IMasterApi masterInvoker;
  private final IMasterCommand masterCommand;
  private final IAuthService authService;
  private final UniqueIdService uniqueIdService;
  private final Set<String> pipelineRetryingPrIds = ConcurrentHashMap.newKeySet();

  public PrService(IPipelinePrCommandRepository prRepository, CodeChangeService codeChangeService,
      RepositoryFactory repositoryFactory, GitRepositoryResolver repositoryResolver,
      PipelineService pipelineService, IPipelineHistoryQueryRepository pipelineHistoryRepository,
      IMasterApi masterInvoker, IMasterCommand masterCommand, IAuthService authService,
      UniqueIdService uniqueIdService) {
    this.prRepository = prRepository;
    this.codeChangeService = codeChangeService;
    this.repositoryFactory = repositoryFactory;
    this.repositoryResolver = repositoryResolver;
    this.pipelineService = pipelineService;
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.masterInvoker = masterInvoker;
    this.masterCommand = masterCommand;
    this.authService = authService;
    this.uniqueIdService = uniqueIdService;
  }

  public List<PipelinePrBO> listPrs(String serviceId, String state) {
    return prRepository.listPrsByService(serviceId, state);
  }

  public PipelinePrBO getPr(String prId) {
    PipelinePrBO pr = prRepository.getPr(prId);
    if (Objects.isNull(pr)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PR);
    }
    return pr;
  }

  /**
   * 创建PR：幂等复用同仓库同源分支的OPEN PR，创建后自动触发该服务的PR发布流水线
   */
  public PipelinePrBO createPr(PrCreateDto dto) {
    if (Objects.isNull(dto) || StringUtils.isBlank(dto.getServiceId())) {
      throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
    }
    CodeChangeBO change = null;
    if (StringUtils.isNotBlank(dto.getChangeId())) {
      change = codeChangeService.getCodeChange(dto.getServiceId(), dto.getChangeId());
      if (Objects.isNull(change) || (StringUtils.isNotBlank(change.getServiceId())
          && !Objects.equals(change.getServiceId(), dto.getServiceId()))) {
        throw new ApiException(ErrorCode.NOT_FOUND_CODE_CHANGE);
      }
    }
    String sourceBranch = firstNonBlank(dto.getSourceBranch(),
        Objects.nonNull(change) ? change.getChangeBranch() : null);
    if (StringUtils.isBlank(sourceBranch)) {
      throw new ApiException(ErrorCode.PR_SOURCE_BRANCH_REQUIRED);
    }
    int requiredCrCount = Objects.isNull(dto.getRequiredCrCount()) ? 1 : dto.getRequiredCrCount();
    if (requiredCrCount < 1 || requiredCrCount > 5) {
      throw new ApiException(ErrorCode.PR_REQUIRED_CR_COUNT_INVALID);
    }
    GitContext ctx = buildGitContext(dto.getServiceId());
    String user = currentUser();
    // 同一仓库同一源分支已有OPEN PR时直接复用，保证重复提交幂等
    List<PipelinePrBO> openPrs = prRepository.listOpenPrsByRepoAndSourceBranch(ctx.platform,
        ctx.repoFullName, sourceBranch);
    if (CollectionUtils.isNotEmpty(openPrs)) {
      PipelinePrBO exist = openPrs.get(0);
      ensurePrPipeline(exist, user);
      return getPr(exist.getPrId());
    }
    PipelineBO pipeline = pipelineService.getServicePrPipeline(dto.getServiceId());
    if (Objects.isNull(pipeline)) {
      throw new ApiException(ErrorCode.PR_PIPELINE_NOT_CONFIGURED);
    }
    String targetBranch = firstNonBlank(dto.getTargetBranch(), ctx.targetBranch);
    String title = firstNonBlank(dto.getTitle(),
        Objects.nonNull(change) ? change.getChangeName() : null, sourceBranch);
    String description = Objects.nonNull(change) ? buildPrDescription(change)
        : Objects.toString(dto.getDescription(), "");
    GitPullRequest gitPr = openOrCreatePullRequest(ctx, sourceBranch, targetBranch, title, description);
    String repoFullName = GitRepositoryIdentity.normalizeFullName(
        firstNonBlank(gitPr.getRepoFullName(), ctx.repoFullName));
    PipelinePrBO exist = prRepository.getPrByPlatformPr(ctx.platform, repoFullName, gitPr.getNumber());
    if (Objects.nonNull(exist)) {
      ensurePrPipeline(exist, user);
      return getPr(exist.getPrId());
    }
    long now = System.currentTimeMillis();
    PipelinePrBO pr = buildNewPr(dto, ctx, pipeline, gitPr, repoFullName, sourceBranch, targetBranch,
        title, description, requiredCrCount, now, user);
    boolean saved;
    try {
      saved = prRepository.savePr(pr);
    } catch (Exception e) {
      log.warn("save pr record conflict maybe concurrent repo={} number={}", repoFullName,
          gitPr.getNumber());
      saved = false;
    }
    if (!saved) {
      exist = prRepository.getPrByPlatformPr(ctx.platform, repoFullName, gitPr.getNumber());
      if (Objects.nonNull(exist)) {
        return getPr(exist.getPrId());
      }
      throw new ApiException(ErrorCode.PR_CREATE_FAILED);
    }
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      ReviewEvaluation evaluation = tryRefreshReviews(pr, ctx, gitPr);
      if (Objects.nonNull(evaluation)) {
        prRepository.updatePr(pr);
      }
    }
    startPrPipeline(pr, pipeline, user);
    return getPr(pr.getPrId());
  }

  private GitPullRequest openOrCreatePullRequest(GitContext ctx, String sourceBranch,
      String targetBranch, String title, String description) {
    GitPullRequest gitPr = null;
    try {
      gitPr = ctx.handler.findOpenPullRequest(sourceBranch, ctx.accessInfo);
      if (Objects.isNull(gitPr)) {
        GitPullRequestCreate create = new GitPullRequestCreate();
        create.setTitle(title);
        create.setDescription(description);
        create.setSourceBranch(sourceBranch);
        create.setTargetBranch(targetBranch);
        create.setDraft(false);
        gitPr = ctx.handler.createPullRequest(create, ctx.accessInfo);
      }
    } catch (Exception e) {
      log.error("create pull request error serviceId={} branch={}", ctx.serviceId, sourceBranch, e);
      try {
        gitPr = ctx.handler.findOpenPullRequest(sourceBranch, ctx.accessInfo);
      } catch (Exception findError) {
        log.warn("find open pull request after create error branch={}", sourceBranch, findError);
      }
      if (Objects.isNull(gitPr)) {
        throw new ApiException(ErrorCode.PR_CREATE_FAILED);
      }
    }
    if (Objects.isNull(gitPr) || Objects.isNull(gitPr.getNumber())) {
      throw new ApiException(ErrorCode.PR_CREATE_FAILED);
    }
    return gitPr;
  }

  private PipelinePrBO buildNewPr(PrCreateDto dto, GitContext ctx, PipelineBO pipeline,
      GitPullRequest gitPr, String repoFullName, String sourceBranch, String targetBranch,
      String title, String description, int requiredCrCount, long now, String user) {
    PipelinePrBO pr = new PipelinePrBO();
    pr.setPrId(uniqueIdService.getUniqueId());
    pr.setServiceId(dto.getServiceId());
    pr.setChangeId(dto.getChangeId());
    pr.setPlatform(ctx.platform);
    pr.setRepoFullName(repoFullName);
    pr.setPrNumber(gitPr.getNumber());
    pr.setTitle(firstNonBlank(gitPr.getTitle(), title));
    pr.setDescription(firstNonBlank(gitPr.getDescription(), description));
    pr.setSourceBranch(firstNonBlank(gitPr.getSourceBranch(), sourceBranch));
    pr.setTargetBranch(firstNonBlank(gitPr.getTargetBranch(), targetBranch));
    pr.setAuthor(gitPr.getAuthor());
    pr.setPrUrl(gitPr.getWebUrl());
    pr.setState(normalizeState(gitPr));
    pr.setReviewStatus(PipelinePrBO.REVIEW_PENDING);
    pr.setRequiredCrCount(requiredCrCount);
    pr.setApprovedCount(0);
    pr.setApprovers("");
    pr.setHeadSha(gitPr.getHeadSha());
    pr.setMergeCommitSha(gitPr.getMergeCommitSha());
    pr.setDraft(Boolean.TRUE.equals(gitPr.getDraft()));
    pr.setCreateTag(Boolean.TRUE.equals(dto.getCreateTag()));
    pr.setDeleteSourceBranch(Boolean.TRUE.equals(dto.getDeleteSourceBranch()));
    pr.setPipelineId(pipeline.getPipelineId());
    pr.setLastOperator(user);
    pr.setLastAction(ACTION_CREATE);
    pr.setLastMessage("创建PR");
    pr.setLastActionTime(now);
    pr.setLastSyncTime(now);
    pr.setCreateUser(user);
    return pr;
  }

  private void ensurePrPipeline(PipelinePrBO pr, String operator) {
    if (!PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      return;
    }
    if (isHistoryRunning(pr.getPipelineHistoryId())) {
      return;
    }
    PipelineBO pipeline = pipelineService.getServicePrPipeline(pr.getServiceId());
    if (Objects.isNull(pipeline)) {
      log.warn("pr pipeline not configured serviceId={} prId={}", pr.getServiceId(), pr.getPrId());
      return;
    }
    startPrPipeline(pr, pipeline, operator);
  }

  private void startPrPipeline(PipelinePrBO pr, PipelineBO pipeline, String operator) {
    if (Objects.isNull(pipeline) || !PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      return;
    }
    try {
      String historyId = pipelineService.executePrPipeline(pipeline, pr.getServiceId(),
          pr.getSourceBranch(), pr.getPrId(), operator);
      PipelinePrBO update = new PipelinePrBO();
      update.setPrId(pr.getPrId());
      update.setPipelineId(pipeline.getPipelineId());
      update.setPipelineHistoryId(historyId);
      prRepository.updatePr(update);
      pr.setPipelineId(pipeline.getPipelineId());
      pr.setPipelineHistoryId(historyId);
    } catch (Exception e) {
      log.error("start pr pipeline failed serviceId={} prId={}", pr.getServiceId(), pr.getPrId(), e);
      PipelinePrBO update = new PipelinePrBO();
      update.setPrId(pr.getPrId());
      update.setLastMessage(truncate(PIPELINE_TRIGGER_FAILED_PREFIX + "：" + safeMessage(e), 500));
      prRepository.updatePr(update);
      schedulePipelineRetry(pr.getPrId(), operator, 1);
    }
  }

  /**
   * 流水线触发请求超时/失败时后台异步补触发，避免PR创建成功后流水线因一次请求失败而一直未执行
   */
  private void schedulePipelineRetry(String prId, String operator, int attempt) {
    if (StringUtils.isBlank(prId) || attempt > MAX_PIPELINE_TRIGGER_RETRY
        || !pipelineRetryingPrIds.add(prId)) {
      return;
    }
    long delay = PIPELINE_TRIGGER_RETRY_DELAY_MILLIS * attempt;
    try {
      PIPELINE_RETRY_EXECUTOR.schedule(() -> {
        boolean retryAgain = false;
        try {
          retryAgain = retryStartPrPipeline(prId, operator, attempt);
        } catch (Exception e) {
          log.warn("retry start pr pipeline error prId={} attempt={}", prId, attempt, e);
        } finally {
          pipelineRetryingPrIds.remove(prId);
        }
        if (retryAgain) {
          schedulePipelineRetry(prId, operator, attempt + 1);
        }
      }, delay, TimeUnit.MILLISECONDS);
    } catch (Exception e) {
      pipelineRetryingPrIds.remove(prId);
      log.warn("schedule pr pipeline retry failed prId={} error={}", prId, safeMessage(e));
    }
  }

  /**
   * 补触发PR流水线：PR已关闭、已关联执行记录或服务未配置PR流水线时跳过
   *
   * @return 是否需要在下一轮继续重试
   */
  boolean retryStartPrPipeline(String prId, String operator, int attempt) {
    PipelinePrBO latest = prRepository.getPr(prId);
    if (Objects.isNull(latest) || !PipelinePrBO.STATE_OPEN.equals(latest.getState())
        || hasPipelineHistory(latest.getPipelineHistoryId())) {
      return false;
    }
    PipelineBO pipeline = pipelineService.getServicePrPipeline(latest.getServiceId());
    if (Objects.isNull(pipeline)) {
      log.warn("pr pipeline not configured serviceId={} prId={}", latest.getServiceId(), prId);
      return false;
    }
    try {
      String historyId = pipelineService.executePrPipeline(pipeline, latest.getServiceId(),
          latest.getSourceBranch(), latest.getPrId(), operator);
      PipelinePrBO update = new PipelinePrBO();
      update.setPrId(prId);
      update.setPipelineId(pipeline.getPipelineId());
      update.setPipelineHistoryId(historyId);
      if (StringUtils.isNotBlank(latest.getLastMessage())
          && latest.getLastMessage().startsWith(PIPELINE_TRIGGER_FAILED_PREFIX)) {
        update.setLastMessage("PR发布流水线已启动");
      }
      prRepository.updatePr(update);
      log.info("retry start pr pipeline success prId={} historyId={} attempt={}", prId,
          historyId, attempt);
      return false;
    } catch (Exception e) {
      log.warn("retry start pr pipeline failed prId={} attempt={} error={}", prId, attempt,
          safeMessage(e));
      PipelinePrBO update = new PipelinePrBO();
      update.setPrId(prId);
      update.setLastMessage(truncate(PIPELINE_TRIGGER_FAILED_PREFIX + "：" + safeMessage(e), 500));
      prRepository.updatePr(update);
      return attempt < MAX_PIPELINE_TRIGGER_RETRY;
    }
  }

  private void restartPrPipeline(PipelinePrBO pr, String operator) {
    if (Objects.equals(pr.getState(), PipelinePrBO.STATE_OPEN)
        && isHistoryRunning(pr.getPipelineHistoryId())) {
      stopHistory(pr.getPipelineHistoryId());
    }
    PipelineBO pipeline = pipelineService.getServicePrPipeline(pr.getServiceId());
    if (Objects.isNull(pipeline)) {
      log.warn("pr pipeline not configured serviceId={} prId={}", pr.getServiceId(), pr.getPrId());
      return;
    }
    startPrPipeline(pr, pipeline, operator);
  }

  private void stopHistory(String historyId) {
    try {
      StopDispatch stopDispatch = new StopDispatch();
      stopDispatch.setTargetId(historyId);
      stopDispatch.setLogType(LogType.PIPELINE);
      StopDispatchResult result = masterInvoker.stopDispatch(stopDispatch);
      log.info("stop pr pipeline historyId={} accepted={}", historyId,
          Objects.nonNull(result) && result.accepted());
    } catch (Exception e) {
      log.warn("stop pr pipeline failed historyId={} error={}", historyId, safeMessage(e));
    }
  }

  private boolean isHistoryRunning(String historyId) {
    if (StringUtils.isBlank(historyId)) {
      return false;
    }
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    return Objects.nonNull(history)
        && Objects.equals(history.getPipelineStatus(), ProcessStatus.RUNNING.getType());
  }

  private boolean hasPipelineHistory(String historyId) {
    if (StringUtils.isBlank(historyId)) {
      return false;
    }
    return Objects.nonNull(pipelineHistoryRepository.getPipelineHistory(historyId));
  }

  /**
   * 按需求/缺陷自动生成PR描述模板
   */
  static String buildPrDescription(CodeChangeBO change) {
    StringBuilder builder = new StringBuilder();
    builder.append("## 变更说明\n");
    String changeDesc = Objects.isNull(change) ? null : change.getChangeDesc();
    builder.append(StringUtils.isBlank(changeDesc) ? "-" : changeDesc).append("\n\n");
    builder.append("## 关联需求/缺陷\n");
    if (Objects.isNull(change) || StringUtils.isBlank(change.getRelationId())) {
      builder.append("- 无");
      return builder.toString();
    }
    builder.append("- ").append(relationTypeLabel(change.getRelationType())).append("：")
        .append(defaultIfBlank(change.getRelationName(), "-"))
        .append("（#").append(change.getRelationId()).append("）");
    return builder.toString();
  }

  private static String relationTypeLabel(Integer relationType) {
    if (Objects.equals(relationType, RelationType.DEMAND.getType())) {
      return "需求";
    }
    if (Objects.equals(relationType, RelationType.BUG.getType())) {
      return "缺陷";
    }
    if (Objects.equals(relationType, RelationType.WORK.getType())) {
      return "工作项";
    }
    return "需求/缺陷";
  }

  /**
   * tag格式：windy_YYYYMMDDHHMMSS_分支名，分支名中的/替换为-
   */
  static String buildTagName(long time, String branch) {
    String safeBranch = defaultIfBlank(branch, "branch").replace("/", "-");
    return "windy_" + TAG_TIME_FORMATTER.format(Instant.ofEpochMilli(time)) + "_" + safeBranch;
  }

  /**
   * 按reviewer取最新有效review（忽略COMMENTED/DISMISSED，PR作者不计）判定CR结果
   */
  static ReviewEvaluation evaluateReviews(String author, Integer requiredCrCount,
      GitPullRequest gitPr, List<GitPullRequestReview> reviews) {
    ReviewEvaluation evaluation = new ReviewEvaluation();
    Map<String, GitPullRequestReview> latestReviews = new LinkedHashMap<>();
    if (CollectionUtils.isNotEmpty(reviews)) {
      for (GitPullRequestReview review : reviews) {
        if (Objects.isNull(review) || StringUtils.isBlank(review.getReviewer())) {
          continue;
        }
        String reviewer = review.getReviewer().trim();
        String reviewerKey = reviewer.toLowerCase(Locale.ROOT);
        if (StringUtils.isNotBlank(author)
            && reviewerKey.equals(author.trim().toLowerCase(Locale.ROOT))) {
          continue;
        }
        String state = upper(review.getState());
        if (!GitPullRequestReview.STATE_APPROVED.equals(state)
            && !GitPullRequestReview.STATE_CHANGES_REQUESTED.equals(state)) {
          continue;
        }
        GitPullRequestReview current = latestReviews.get(reviewerKey);
        if (Objects.isNull(current) || isNewerOrSame(review, current)) {
          latestReviews.put(reviewerKey, review);
        }
      }
    }
    List<String> approvers = new ArrayList<>();
    boolean changesRequested = false;
    for (GitPullRequestReview review : latestReviews.values()) {
      if (GitPullRequestReview.STATE_APPROVED.equals(upper(review.getState()))) {
        approvers.add(review.getReviewer().trim());
      } else {
        changesRequested = true;
      }
    }
    int required = Objects.isNull(requiredCrCount) || requiredCrCount < 1 ? 1 : requiredCrCount;
    evaluation.approvedCount = approvers.size();
    evaluation.approvers = String.join(",", approvers);
    evaluation.hasChangesRequested = changesRequested;
    boolean prOpen = Objects.isNull(gitPr)
        || GitPullRequest.STATE_OPEN.equals(normalizeState(gitPr));
    boolean draft = Objects.nonNull(gitPr) && Boolean.TRUE.equals(gitPr.getDraft());
    if (!prOpen || draft) {
      evaluation.reviewStatus = PipelinePrBO.REVIEW_PENDING;
    } else if (changesRequested) {
      evaluation.reviewStatus = PipelinePrBO.REVIEW_CHANGES_REQUESTED;
    } else if (approvers.size() >= required) {
      evaluation.reviewStatus = PipelinePrBO.REVIEW_APPROVED;
    } else {
      evaluation.reviewStatus = PipelinePrBO.REVIEW_PENDING;
    }
    evaluation.approved = PipelinePrBO.REVIEW_APPROVED.equals(evaluation.reviewStatus);
    return evaluation;
  }

  private static boolean isNewerOrSame(GitPullRequestReview candidate,
      GitPullRequestReview current) {
    Long candidateTime = candidate.getSubmittedAt();
    Long currentTime = current.getSubmittedAt();
    if (Objects.isNull(candidateTime) && Objects.isNull(currentTime)) {
      return true;
    }
    if (Objects.isNull(candidateTime)) {
      return false;
    }
    if (Objects.isNull(currentTime)) {
      return true;
    }
    return candidateTime >= currentTime;
  }

  private ReviewEvaluation refreshReviewSnapshot(PipelinePrBO pr, GitContext ctx,
      GitPullRequest gitPr) {
    List<GitPullRequestReview> reviews = ctx.handler.listPullRequestReviews(pr.getPrNumber(),
        ctx.accessInfo);
    ReviewEvaluation evaluation = evaluateReviews(
        firstNonBlank(pr.getAuthor(), Objects.nonNull(gitPr) ? gitPr.getAuthor() : null),
        pr.getRequiredCrCount(), gitPr, reviews);
    pr.setReviewStatus(evaluation.reviewStatus);
    pr.setApprovedCount(evaluation.approvedCount);
    pr.setApprovers(evaluation.approvers);
    return evaluation;
  }

  private ReviewEvaluation tryRefreshReviews(PipelinePrBO pr, GitContext ctx,
      GitPullRequest gitPr) {
    try {
      return refreshReviewSnapshot(pr, ctx, gitPr);
    } catch (Exception e) {
      log.warn("load pr reviews failed prId={} number={} error={}", pr.getPrId(),
          pr.getPrNumber(), safeMessage(e));
      return null;
    }
  }

  /**
   * master执行PR审核节点时主动查询一次Git CR状态
   */
  public PrNodeSyncResult syncPrReview(PrNodeRequest request) {
    PipelinePrBO pr = resolvePr(request);
    if (Objects.isNull(pr)) {
      return failResult(ProcessStatus.FAIL, "PR记录不存在");
    }
    GitContext ctx;
    GitPullRequest gitPr;
    try {
      ctx = buildGitContext(pr.getServiceId());
      gitPr = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
    } catch (Exception e) {
      log.warn("query pr review state failed prId={} error={}", pr.getPrId(), safeMessage(e));
      return waitingResult(pr, "查询Git平台PR状态异常，等待Webhook同步");
    }
    if (Objects.isNull(gitPr)) {
      return waitingResult(pr, "未查询到Git平台PR，等待Webhook同步");
    }
    applyGitSnapshot(pr, gitPr);
    pr.setState(normalizeState(gitPr));
    ReviewEvaluation evaluation = null;
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      evaluation = tryRefreshReviews(pr, ctx, gitPr);
    }
    pr.setLastSyncTime(System.currentTimeMillis());
    prRepository.updatePr(pr);
    if (!PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      return buildTerminalResult(pr);
    }
    if (Objects.isNull(evaluation)) {
      return waitingResult(pr, "查询PR审核状态异常，等待Webhook同步");
    }
    return buildReviewSyncResult(pr, evaluation);
  }

  private PrNodeSyncResult buildReviewSyncResult(PipelinePrBO pr, ReviewEvaluation evaluation) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(true);
    result.setPrState(pr.getState());
    List<String> messages = new ArrayList<>();
    if (Boolean.TRUE.equals(pr.getDraft())) {
      result.setStatus(ProcessStatus.RUNNING.getType());
      messages.add("PR为草稿状态，等待转为正式PR");
    } else if (evaluation.approved) {
      result.setStatus(ProcessStatus.SUCCESS.getType());
      messages.add(reviewMessage(pr, evaluation));
    } else {
      result.setStatus(ProcessStatus.RUNNING.getType());
      messages.add(reviewMessage(pr, evaluation));
    }
    result.setMessageList(messages);
    result.setMessage(messages.get(0));
    return result;
  }

  private String reviewMessage(PipelinePrBO pr, ReviewEvaluation evaluation) {
    int required = requiredOf(pr);
    if (evaluation.approved) {
      return "PR审核通过：已通过CR " + evaluation.approvedCount + "/" + required
          + (StringUtils.isNotBlank(evaluation.approvers)
              ? "（审核人：" + evaluation.approvers + "）" : "");
    }
    if (evaluation.hasChangesRequested) {
      return "PR审核中：存在未解决的修改要求，当前已通过CR " + evaluation.approvedCount + "/"
          + required;
    }
    return "等待CR审核：已通过CR " + evaluation.approvedCount + "/" + required;
  }

  private PrNodeSyncResult buildTerminalResult(PipelinePrBO pr) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(true);
    result.setPrState(pr.getState());
    long now = System.currentTimeMillis();
    if (PipelinePrBO.STATE_CLOSED.equals(pr.getState())) {
      long time = Objects.nonNull(pr.getClosedTime()) ? pr.getClosedTime() : now;
      String message = closedMessage(firstNonBlank(pr.getClosedBy(), pr.getLastOperator()), time);
      result.setStatus(ProcessStatus.STOP.getType());
      result.setTerminateHistory(true);
      result.setMessage(message);
      result.setMessageList(Collections.singletonList(message));
      return result;
    }
    long time = Objects.nonNull(pr.getMergedTime()) ? pr.getMergedTime() : now;
    String merger = firstNonBlank(pr.getMergedBy(), pr.getLastOperator());
    result.setMergeCommitSha(pr.getMergeCommitSha());
    result.setTagName(pr.getTagName());
    if (isWindyMerged(pr)) {
      String message = "PR已合并（合并人：" + defaultIfBlank(merger, "unknown") + "，时间："
          + formatTime(time) + "）";
      result.setStatus(ProcessStatus.SUCCESS.getType());
      result.setMessage(message);
      result.setMessageList(Collections.singletonList(message));
    } else {
      String message = mergedMessage(merger, time);
      result.setStatus(ProcessStatus.STOP.getType());
      result.setTerminateHistory(true);
      result.setMessage(message);
      result.setMessageList(Collections.singletonList(message));
    }
    return result;
  }

  /**
   * master执行PR合并节点：校验CR通过后调用Git平台合并API，并按创建PR时选项建tag/删源分支
   */
  public PrNodeSyncResult mergePr(PrNodeRequest request) {
    PipelinePrBO pr = resolvePr(request);
    if (Objects.isNull(pr)) {
      return failResult(ProcessStatus.FAIL, "PR记录不存在");
    }
    String operator = firstNonBlank(Objects.nonNull(request) ? request.getOperator() : null,
        pr.getLastOperator(), pr.getCreateUser(), DEFAULT_USER);
    GitContext ctx;
    try {
      ctx = buildGitContext(pr.getServiceId());
    } catch (Exception e) {
      log.error("build git context failed prId={}", pr.getPrId(), e);
      return failResult(ProcessStatus.FAIL, "获取Git仓库配置失败：" + safeMessage(e));
    }
    if (PipelinePrBO.STATE_MERGED.equals(pr.getState())) {
      if (isWindyMerged(pr)) {
        return executePostMergeActions(pr, ctx, operator);
      }
      return buildTerminalResult(pr);
    }
    GitPullRequest gitPr;
    try {
      gitPr = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
    } catch (Exception e) {
      log.error("query pr before merge failed prId={}", pr.getPrId(), e);
      return failResult(ProcessStatus.FAIL, "查询PR状态失败：" + safeMessage(e));
    }
    if (Objects.isNull(gitPr)) {
      return failResult(ProcessStatus.FAIL, "未查询到Git平台PR，无法合并");
    }
    applyGitSnapshot(pr, gitPr);
    pr.setState(normalizeState(gitPr));
    pr.setLastSyncTime(System.currentTimeMillis());
    if (PipelinePrBO.STATE_MERGED.equals(pr.getState())) {
      prRepository.updatePr(pr);
      return isWindyMerged(pr) ? executePostMergeActions(pr, ctx, operator)
          : buildTerminalResult(pr);
    }
    if (PipelinePrBO.STATE_CLOSED.equals(pr.getState())) {
      prRepository.updatePr(pr);
      return buildTerminalResult(pr);
    }
    // 合并前再次校验PR仍OPEN且CR已通过
    ReviewEvaluation evaluation = tryRefreshReviews(pr, ctx, gitPr);
    prRepository.updatePr(pr);
    if (Objects.isNull(evaluation)) {
      return failResult(ProcessStatus.FAIL, "查询PR审核状态失败，无法合并");
    }
    if (!evaluation.approved) {
      return failResult(ProcessStatus.FAIL,
          "PR尚未满足CR审核通过条件（已通过CR " + evaluation.approvedCount + "/" + requiredOf(pr)
              + "）");
    }
    long now = System.currentTimeMillis();
    // 先标记Windy发起的合并，避免webhook MERGED事件竞态被误判为外部合并
    pr.setLastAction(ACTION_WINDY_MERGE_STARTED);
    pr.setLastOperator(operator);
    pr.setLastActionTime(now);
    pr.setLastMessage("开始合并PR");
    pr.setLastSyncTime(now);
    prRepository.updatePr(pr);
    GitPullRequest merged;
    try {
      merged = ctx.handler.mergePullRequest(pr.getPrNumber(), null, null, ctx.accessInfo);
    } catch (Exception mergeError) {
      log.error("merge pr api failed prId={} number={}", pr.getPrId(), pr.getPrNumber(),
          mergeError);
      GitPullRequest recheck = null;
      try {
        recheck = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
      } catch (Exception ignore) {
        log.warn("recheck pr after merge error failed prId={}", pr.getPrId());
      }
      if (Objects.nonNull(recheck)
          && PipelinePrBO.STATE_MERGED.equals(normalizeState(recheck))) {
        merged = recheck;
      } else {
        PipelinePrBO revert = new PipelinePrBO();
        revert.setPrId(pr.getPrId());
        revert.setLastAction(ACTION_MERGE_FAILED);
        revert.setLastMessage(truncate("合并PR失败：" + safeMessage(mergeError), 500));
        revert.setLastOperator(operator);
        revert.setLastActionTime(System.currentTimeMillis());
        prRepository.updatePr(revert);
        return failResult(ProcessStatus.FAIL, "合并PR失败：" + safeMessage(mergeError));
      }
    }
    long mergedNow = System.currentTimeMillis();
    if (Objects.nonNull(merged)) {
      applyGitSnapshot(pr, merged);
    }
    pr.setState(PipelinePrBO.STATE_MERGED);
    pr.setMergedBy(firstNonBlank(Objects.nonNull(merged) ? merged.getMergedBy() : null,
        operator));
    pr.setMergedTime(firstNonNull(Objects.nonNull(merged) ? merged.getMergedTime() : null,
        mergedNow));
    pr.setLastAction(ACTION_WINDY_MERGED);
    pr.setLastOperator(operator);
    pr.setLastActionTime(mergedNow);
    pr.setLastMessage("合并PR成功");
    pr.setLastSyncTime(mergedNow);
    prRepository.updatePr(pr);
    return executePostMergeActions(pr, ctx, operator);
  }

  private PrNodeSyncResult executePostMergeActions(PipelinePrBO pr, GitContext ctx,
      String operator) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(true);
    result.setPrState(pr.getState());
    List<String> messages = new ArrayList<>();
    long mergedTime = firstNonNull(pr.getMergedTime(), System.currentTimeMillis());
    messages.add("PR已合并（合并人：" + defaultIfBlank(pr.getMergedBy(), operator) + "，时间："
        + formatTime(mergedTime) + "）");
    List<String> errors = new ArrayList<>();
    if (Boolean.TRUE.equals(pr.getCreateTag())) {
      try {
        String tagName = pr.getTagName();
        if (StringUtils.isBlank(tagName)) {
          tagName = buildTagName(mergedTime, pr.getSourceBranch());
          String ref = firstNonBlank(pr.getMergeCommitSha(), pr.getTargetBranch());
          ctx.handler.createTag(tagName, ref, ctx.accessInfo);
          pr.setTagName(tagName);
          PipelinePrBO tagUpdate = new PipelinePrBO();
          tagUpdate.setPrId(pr.getPrId());
          tagUpdate.setTagName(tagName);
          prRepository.updatePr(tagUpdate);
        }
        messages.add("已创建tag：" + tagName);
      } catch (Exception e) {
        log.error("create tag failed prId={}", pr.getPrId(), e);
        errors.add("创建tag失败：" + safeMessage(e));
      }
    }
    if (Boolean.TRUE.equals(pr.getDeleteSourceBranch())) {
      try {
        boolean branchExists = true;
        List<String> branches = ctx.handler.listBranch(ctx.accessInfo);
        if (Objects.nonNull(branches)) {
          branchExists = branches.stream()
              .anyMatch(branch -> Objects.equals(branch, pr.getSourceBranch()));
        }
        if (branchExists && StringUtils.isNotBlank(pr.getSourceBranch())) {
          ctx.handler.deleteBranch(pr.getSourceBranch(), ctx.accessInfo);
          messages.add("已删除源分支：" + pr.getSourceBranch());
        } else {
          messages.add("源分支已不存在：" + pr.getSourceBranch());
        }
      } catch (Exception e) {
        log.error("delete source branch failed prId={}", pr.getPrId(), e);
        errors.add("删除源分支失败：" + safeMessage(e));
      }
    }
    result.setMergeCommitSha(pr.getMergeCommitSha());
    result.setTagName(pr.getTagName());
    if (!errors.isEmpty()) {
      messages.addAll(errors);
      result.setStatus(ProcessStatus.FAIL.getType());
      result.setSuccess(false);
      result.setMessage(String.join("；", errors));
    } else {
      result.setStatus(ProcessStatus.SUCCESS.getType());
      result.setMessage(messages.get(0));
    }
    result.setMessageList(messages);
    PipelinePrBO update = new PipelinePrBO();
    update.setPrId(pr.getPrId());
    update.setTagName(pr.getTagName());
    update.setLastAction(ACTION_WINDY_MERGED);
    update.setLastOperator(operator);
    update.setLastMessage(truncate(errors.isEmpty() ? messages.get(messages.size() - 1)
        : String.join("；", errors), 500));
    update.setLastActionTime(System.currentTimeMillis());
    update.setLastSyncTime(System.currentTimeMillis());
    prRepository.updatePr(update);
    return result;
  }

  /**
   * 页面「同步状态/刷新」按钮兜底：主动查询Git平台并同步PR节点与流水线；无PR流水线执行记录时补触发
   */
  public PipelinePrBO syncPr(String prId) {
    PipelinePrBO pr = getPr(prId);
    String operator = firstNonBlank(currentUser(), pr.getLastOperator(), DEFAULT_USER);
    GitContext ctx;
    GitPullRequest gitPr;
    try {
      ctx = buildGitContext(pr.getServiceId());
      gitPr = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
    } catch (Exception e) {
      log.error("sync pr failed prId={}", prId, e);
      if (e instanceof ApiException && Objects.equals(((ApiException) e).getCode(),
          ErrorCode.SYSTEM_GIT_NOT_CONFIGURED.getCode())) {
        throw (ApiException) e;
      }
      throw new ApiException(ErrorCode.PR_SYNC_FAILED);
    }
    if (Objects.isNull(gitPr)) {
      throw new ApiException(ErrorCode.PR_SYNC_FAILED);
    }
    applyGitSnapshot(pr, gitPr);
    pr.setState(normalizeState(gitPr));
    ReviewEvaluation evaluation = null;
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      evaluation = tryRefreshReviews(pr, ctx, gitPr);
    }
    long now = System.currentTimeMillis();
    pr.setLastSyncTime(now);
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      pr.setLastOperator(operator);
      pr.setLastAction(ACTION_SYNC);
      pr.setLastActionTime(now);
      pr.setLastMessage(truncate(Objects.nonNull(evaluation)
          ? reviewMessage(pr, evaluation) : "同步PR状态", 500));
    }
    prRepository.updatePr(pr);
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())
        && !hasPipelineHistory(pr.getPipelineHistoryId())) {
      // 创建PR时流水线触发失败等无执行记录场景：同步状态时兜底补触发PR发布流水线
      ensurePrPipeline(pr, operator);
    }
    syncToMasterAfterRefresh(pr, evaluation);
    return getPr(prId);
  }

  private void syncToMasterAfterRefresh(PipelinePrBO pr, ReviewEvaluation evaluation) {
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      if (Objects.nonNull(evaluation)) {
        notifyReviewProgress(pr, evaluation);
      }
      return;
    }
    syncTerminalStateToMaster(pr);
  }

  /**
   * Windy「驳回」：等价于关闭Git平台PR，然后同步节点状态
   */
  public PipelinePrBO closePr(String prId) {
    PipelinePrBO pr = getPr(prId);
    if (PipelinePrBO.STATE_MERGED.equals(pr.getState())) {
      throw new ApiException(ErrorCode.PR_NOT_OPEN);
    }
    if (PipelinePrBO.STATE_CLOSED.equals(pr.getState())) {
      return pr;
    }
    String operator = firstNonBlank(currentUser(), pr.getCreateUser(), DEFAULT_USER);
    GitContext ctx = buildGitContext(pr.getServiceId());
    boolean closed = false;
    try {
      ctx.handler.closePullRequest(pr.getPrNumber(), ctx.accessInfo);
      closed = true;
    } catch (Exception e) {
      log.error("close pr api failed prId={}", prId, e);
      try {
        GitPullRequest recheck = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
        closed = Objects.nonNull(recheck)
            && PipelinePrBO.STATE_CLOSED.equals(normalizeState(recheck));
      } catch (Exception ignore) {
        log.warn("recheck closed pr failed prId={}", prId);
      }
    }
    if (!closed) {
      throw new ApiException(ErrorCode.PR_CLOSE_FAILED);
    }
    long now = System.currentTimeMillis();
    pr.setState(PipelinePrBO.STATE_CLOSED);
    pr.setClosedBy(operator);
    pr.setClosedTime(now);
    pr.setLastOperator(operator);
    pr.setLastAction(ACTION_CLOSE);
    pr.setLastMessage("在Windy驳回并关闭PR");
    pr.setLastActionTime(now);
    pr.setLastSyncTime(now);
    prRepository.updatePr(pr);
    notifyMaster(pr, null, ProcessStatus.STOP,
        Collections.singletonList(closedMessage(operator, now)), true);
    return getPr(prId);
  }

  @Override
  public void handlePrEvent(GitWebhookEvent event) {
    if (Objects.isNull(event) || StringUtils.isBlank(event.getEventType())) {
      return;
    }
    if (Objects.equals(GitEventType.PUSH.getType(), event.getEventType())) {
      handlePushEvent(event);
    } else if (Objects.equals(GitEventType.PULL_REQUEST.getType(), event.getEventType())) {
      handlePullRequestEvent(event);
    } else if (Objects.equals(GitEventType.PULL_REQUEST_REVIEW.getType(),
        event.getEventType())) {
      handleReviewEvent(event);
    }
  }

  /**
   * 源分支有新push：停止该PR当前未完成的PR流水线并自动重跑新运行
   */
  private void handlePushEvent(GitWebhookEvent event) {
    if (StringUtils.isBlank(event.getBranch())) {
      return;
    }
    String serviceId = firstNonBlank(event.getRelatedServiceId(), resolveServiceId(event));
    if (StringUtils.isBlank(serviceId)) {
      return;
    }
    GitContext ctx;
    try {
      ctx = buildGitContext(serviceId);
    } catch (Exception e) {
      log.warn("handle pr push event build context failed serviceId={}", serviceId);
      return;
    }
    String repoFullName = GitRepositoryIdentity.normalizeFullName(firstNonBlank(
        event.getRepoFullName(), ctx.repoFullName,
        GitRepositoryIdentity.fullNameFromUrl(firstNonBlank(event.getRepoUrl(),
            event.getRepository()))));
    List<PipelinePrBO> openPrs = prRepository.listOpenPrsByRepoAndSourceBranch(
        resolveEventPlatform(event, ctx.platform), repoFullName, event.getBranch());
    if (CollectionUtils.isEmpty(openPrs)) {
      openPrs = prRepository.listPrsByService(serviceId, PipelinePrBO.STATE_OPEN).stream()
          .filter(pr -> Objects.equals(pr.getSourceBranch(), event.getBranch()))
          .collect(Collectors.toList());
    }
    for (PipelinePrBO pr : openPrs) {
      try {
        if (StringUtils.isNotBlank(event.getHeadSha())
            && Objects.equals(event.getHeadSha(), pr.getHeadSha())) {
          // 重复事件或已同步的提交，幂等忽略不重跑
          continue;
        }
        long now = System.currentTimeMillis();
        PipelinePrBO update = new PipelinePrBO();
        update.setPrId(pr.getPrId());
        update.setHeadSha(event.getHeadSha());
        update.setLastOperator(firstNonBlank(event.getOperator(), pr.getLastOperator()));
        update.setLastAction(ACTION_PUSH);
        update.setLastMessage("源分支有新提交");
        update.setLastActionTime(now);
        update.setLastSyncTime(now);
        prRepository.updatePr(update);
        pr.setHeadSha(firstNonBlank(event.getHeadSha(), pr.getHeadSha()));
        restartPrPipeline(pr, firstNonBlank(event.getOperator(), pr.getLastOperator(),
            DEFAULT_USER));
      } catch (Exception e) {
        log.error("handle pr push event error prId={}", pr.getPrId(), e);
      }
    }
  }

  private void handlePullRequestEvent(GitWebhookEvent event) {
    PipelinePrBO pr = findPr(event);
    if (Objects.isNull(pr)) {
      log.info("pr record not found number={} repo={} action={}", event.getPrNumber(),
          event.getRepoFullName(), event.getAction());
      return;
    }
    String action = upper(event.getAction());
    String operator = firstNonBlank(event.getOperator(), event.getPrAuthor(),
        pr.getLastOperator(), "unknown");
    long now = System.currentTimeMillis();
    if (GitPrAction.MERGED.name().equals(action)) {
      handleMergedEvent(pr, event, operator, now);
      return;
    }
    if (GitPrAction.CLOSED.name().equals(action)) {
      handleClosedEvent(pr, event, operator, now);
      return;
    }
    if (PipelinePrBO.STATE_CLOSED.equals(pr.getState())
        || PipelinePrBO.STATE_MERGED.equals(pr.getState())) {
      // 本地已是终态时忽略迟到的非终态事件，避免乱序webhook把状态改回OPEN
      return;
    }
    if (GitPrAction.SYNCHRONIZED.name().equals(action)) {
      boolean sameSha = StringUtils.isNotBlank(event.getHeadSha())
          && Objects.equals(event.getHeadSha(), pr.getHeadSha());
      applyEventSnapshot(pr, event, now);
      pr.setState(PipelinePrBO.STATE_OPEN);
      pr.setLastOperator(operator);
      pr.setLastAction(GitPrAction.SYNCHRONIZED.name());
      pr.setLastActionTime(now);
      pr.setLastMessage("源分支有新提交");
      pr.setLastSyncTime(now);
      prRepository.updatePr(pr);
      if (!sameSha) {
        restartPrPipeline(pr, operator);
      } else if (!isHistoryRunning(pr.getPipelineHistoryId())) {
        ensurePrPipeline(pr, operator);
      }
      return;
    }
    if (GitPrAction.OPENED.name().equals(action) || GitPrAction.REOPENED.name().equals(action)) {
      applyEventSnapshot(pr, event, now);
      pr.setState(PipelinePrBO.STATE_OPEN);
      pr.setLastOperator(operator);
      pr.setLastAction(action);
      pr.setLastActionTime(now);
      pr.setLastMessage(GitPrAction.OPENED.name().equals(action) ? "在Git平台创建PR" : "重新打开PR");
      pr.setLastSyncTime(now);
      prRepository.updatePr(pr);
      ensurePrPipeline(pr, operator);
      return;
    }
    if (GitPrAction.UPDATED.name().equals(action)) {
      handleUpdatedEvent(pr, event, now);
    }
  }

  private void handleUpdatedEvent(PipelinePrBO pr, GitWebhookEvent event, long now) {
    applyEventSnapshot(pr, event, now);
    if (StringUtils.isNotBlank(event.getPrState())
        && PipelinePrBO.STATE_OPEN.equals(normalizeEventState(event.getPrState(),
        event.getMerged()))) {
      pr.setState(PipelinePrBO.STATE_OPEN);
    }
    pr.setLastSyncTime(now);
    if (!PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      prRepository.updatePr(pr);
      return;
    }
    GitContext ctx;
    GitPullRequest gitPr = null;
    try {
      ctx = buildGitContext(pr.getServiceId());
      gitPr = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
    } catch (Exception e) {
      log.warn("handle pr updated event query failed prId={} error={}", pr.getPrId(),
          safeMessage(e));
      prRepository.updatePr(pr);
      return;
    }
    if (Objects.isNull(gitPr)) {
      prRepository.updatePr(pr);
      return;
    }
    applyGitSnapshot(pr, gitPr);
    pr.setState(normalizeState(gitPr));
    if (PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      ReviewEvaluation evaluation = tryRefreshReviews(pr, ctx, gitPr);
      prRepository.updatePr(pr);
      if (Objects.nonNull(evaluation)) {
        notifyReviewProgress(pr, evaluation);
      }
    } else {
      prRepository.updatePr(pr);
      syncTerminalStateToMaster(pr);
    }
  }

  private void handleClosedEvent(PipelinePrBO pr, GitWebhookEvent event, String operator,
      long now) {
    if (PipelinePrBO.STATE_MERGED.equals(pr.getState())) {
      return;
    }
    applyEventSnapshot(pr, event, now);
    pr.setState(PipelinePrBO.STATE_CLOSED);
    String closedBy = firstNonBlank(event.getOperator(), pr.getClosedBy(), event.getPrAuthor(),
        "unknown");
    pr.setClosedBy(closedBy);
    if (Objects.isNull(pr.getClosedTime())) {
      pr.setClosedTime(now);
    }
    pr.setLastOperator(closedBy);
    pr.setLastAction(GitPrAction.CLOSED.name());
    pr.setLastMessage("在Git平台关闭PR");
    pr.setLastActionTime(now);
    pr.setLastSyncTime(now);
    prRepository.updatePr(pr);
    notifyMaster(pr, null, ProcessStatus.STOP,
        Collections.singletonList(closedMessage(closedBy, pr.getClosedTime())), true);
  }

  private void handleMergedEvent(PipelinePrBO pr, GitWebhookEvent event, String operator,
      long now) {
    boolean windyMerged = isWindyMerged(pr);
    applyEventSnapshot(pr, event, now);
    pr.setState(PipelinePrBO.STATE_MERGED);
    if (StringUtils.isNotBlank(event.getMergeCommitSha())) {
      pr.setMergeCommitSha(event.getMergeCommitSha());
    }
    if (!windyMerged || StringUtils.isBlank(pr.getMergedBy())) {
      pr.setMergedBy(firstNonBlank(event.getOperator(), pr.getMergedBy(), event.getPrAuthor(),
          "unknown"));
    }
    if (Objects.isNull(pr.getMergedTime())) {
      pr.setMergedTime(now);
    }
    pr.setLastSyncTime(now);
    if (windyMerged) {
      // Windy合并节点正在/已经完成合并与后续动作，这里只同步快照，不重复终止流水线
      prRepository.updatePr(pr);
      return;
    }
    String merger = defaultIfBlank(pr.getMergedBy(), operator);
    pr.setLastOperator(merger);
    pr.setLastAction(GitPrAction.MERGED.name());
    pr.setLastMessage("在Git平台合并PR");
    pr.setLastActionTime(now);
    prRepository.updatePr(pr);
    notifyMaster(pr, null, ProcessStatus.STOP,
        Collections.singletonList(mergedMessage(merger, pr.getMergedTime())), true);
  }

  private void handleReviewEvent(GitWebhookEvent event) {
    PipelinePrBO pr = findPr(event);
    if (Objects.isNull(pr)) {
      log.info("pr record not found for review event number={} repo={}", event.getPrNumber(),
          event.getRepoFullName());
      return;
    }
    if (!PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      return;
    }
    GitContext ctx;
    GitPullRequest gitPr;
    try {
      ctx = buildGitContext(pr.getServiceId());
      gitPr = ctx.handler.getPullRequest(pr.getPrNumber(), ctx.accessInfo);
    } catch (Exception e) {
      log.warn("handle pr review event query failed prId={} error={}", pr.getPrId(),
          safeMessage(e));
      return;
    }
    if (Objects.isNull(gitPr)) {
      return;
    }
    long now = System.currentTimeMillis();
    applyGitSnapshot(pr, gitPr);
    pr.setState(normalizeState(gitPr));
    pr.setLastOperator(firstNonBlank(event.getReviewer(), event.getOperator(),
        pr.getLastOperator()));
    pr.setLastAction(firstNonBlank(event.getAction(), GitPrAction.REVIEW_SUBMITTED.name()));
    pr.setLastMessage(truncate(firstNonBlank(event.getReviewState(), event.getAction()), 500));
    pr.setLastActionTime(now);
    pr.setLastSyncTime(now);
    if (!PipelinePrBO.STATE_OPEN.equals(pr.getState())) {
      prRepository.updatePr(pr);
      syncTerminalStateToMaster(pr);
      return;
    }
    ReviewEvaluation evaluation = tryRefreshReviews(pr, ctx, gitPr);
    prRepository.updatePr(pr);
    if (Objects.nonNull(evaluation)) {
      notifyReviewProgress(pr, evaluation);
    }
  }

  private void notifyReviewProgress(PipelinePrBO pr, ReviewEvaluation evaluation) {
    ProcessStatus status = evaluation.approved ? ProcessStatus.SUCCESS : ProcessStatus.RUNNING;
    notifyMaster(pr, ExecuteType.PR_REVIEW.name(), status,
        Collections.singletonList(reviewMessage(pr, evaluation)), false);
  }

  private void syncTerminalStateToMaster(PipelinePrBO pr) {
    long now = System.currentTimeMillis();
    if (PipelinePrBO.STATE_CLOSED.equals(pr.getState())) {
      notifyMaster(pr, null, ProcessStatus.STOP,
          Collections.singletonList(closedMessage(
              firstNonBlank(pr.getClosedBy(), pr.getLastOperator()),
              firstNonNull(pr.getClosedTime(), now))), true);
    } else if (PipelinePrBO.STATE_MERGED.equals(pr.getState()) && !isWindyMerged(pr)) {
      notifyMaster(pr, null, ProcessStatus.STOP,
          Collections.singletonList(mergedMessage(
              firstNonBlank(pr.getMergedBy(), pr.getLastOperator()),
              firstNonNull(pr.getMergedTime(), now))), true);
    }
  }

  private void applyEventSnapshot(PipelinePrBO pr, GitWebhookEvent event, long now) {
    if (StringUtils.isNotBlank(event.getPrTitle())) {
      pr.setTitle(event.getPrTitle());
    }
    if (StringUtils.isNotBlank(event.getPrDescription())) {
      pr.setDescription(event.getPrDescription());
    }
    if (StringUtils.isNotBlank(event.getPrUrl())) {
      pr.setPrUrl(event.getPrUrl());
    }
    if (StringUtils.isNotBlank(event.getPrAuthor()) && StringUtils.isBlank(pr.getAuthor())) {
      pr.setAuthor(event.getPrAuthor());
    }
    if (Objects.nonNull(event.getDraft())) {
      pr.setDraft(event.getDraft());
    }
    if (StringUtils.isNotBlank(event.getHeadSha())) {
      pr.setHeadSha(event.getHeadSha());
    }
    pr.setLastSyncTime(now);
  }

  private PipelinePrBO findPr(GitWebhookEvent event) {
    if (Objects.isNull(event) || Objects.isNull(event.getPrNumber())) {
      return null;
    }
    String platform = resolveEventPlatform(event, "");
    String repoFullName = GitRepositoryIdentity.normalizeFullName(firstNonBlank(
        event.getRepoFullName(), GitRepositoryIdentity.fullNameFromUrl(event.getRepoUrl())));
    if (StringUtils.isNotBlank(repoFullName)) {
      PipelinePrBO pr = prRepository.getPrByPlatformPr(platform, repoFullName,
          event.getPrNumber());
      if (Objects.nonNull(pr)) {
        return pr;
      }
    }
    String urlFullName = GitRepositoryIdentity.fullNameFromUrl(
        firstNonBlank(event.getRepoUrl(), event.getRepository()));
    if (StringUtils.isNotBlank(urlFullName) && !Objects.equals(urlFullName, repoFullName)) {
      PipelinePrBO pr = prRepository.getPrByPlatformPr(platform, urlFullName,
          event.getPrNumber());
      if (Objects.nonNull(pr)) {
        return pr;
      }
    }
    MicroserviceBO service = repositoryResolver.resolve(event);
    if (Objects.isNull(service)) {
      return null;
    }
    List<PipelinePrBO> prs = prRepository.listPrsByService(service.getServiceId(), null);
    return prs.stream()
        .filter(pr -> Objects.equals(pr.getPrNumber(), event.getPrNumber()))
        .filter(pr -> StringUtils.isBlank(platform) || StringUtils.isBlank(pr.getPlatform())
            || platform.equalsIgnoreCase(pr.getPlatform()))
        .findFirst().orElse(null);
  }

  private PipelinePrBO resolvePr(PrNodeRequest request) {
    if (Objects.isNull(request)) {
      return null;
    }
    if (StringUtils.isNotBlank(request.getPrId())) {
      PipelinePrBO pr = prRepository.getPr(request.getPrId());
      if (Objects.nonNull(pr)) {
        return pr;
      }
    }
    if (StringUtils.isNotBlank(request.getHistoryId())) {
      List<PipelinePrBO> prs = prRepository.listPrsByHistoryId(request.getHistoryId());
      return CollectionUtils.isEmpty(prs) ? null : prs.get(0);
    }
    return null;
  }

  private String resolveServiceId(GitWebhookEvent event) {
    MicroserviceBO service = repositoryResolver.resolve(event);
    return Objects.isNull(service) ? null : service.getServiceId();
  }

  private GitContext buildGitContext(String serviceId) {
    if (StringUtils.isBlank(serviceId)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }
    GitAccessInfo accessInfo = repositoryFactory.getServiceRepositoryAccessInfo(serviceId);
    IGitRepositoryHandler handler = repositoryFactory.getRepository(accessInfo.getGitType());
    String platform = resolvePlatform(accessInfo.getGitType());
    String repoFullName = GitRepositoryIdentity.normalizeFullName(
        handler.getRepositoryFullName(accessInfo));
    if (StringUtils.isBlank(repoFullName)) {
      repoFullName = GitRepositoryIdentity.normalizeFullName(
          Objects.toString(accessInfo.getOwner(), "") + "/" + accessInfo.getGitServiceName());
    }
    String targetBranch = StringUtils.isNotBlank(accessInfo.getMainBranch())
        ? accessInfo.getMainBranch() : "master";
    return new GitContext(serviceId, accessInfo, handler, platform, repoFullName, targetBranch);
  }

  private static String resolvePlatform(String gitType) {
    return GitType.exchange(gitType).name().toLowerCase(Locale.ROOT);
  }

  private static String resolveEventPlatform(GitWebhookEvent event, String fallback) {
    if (StringUtils.isNotBlank(event.getGitType())) {
      return resolvePlatform(event.getGitType());
    }
    if (StringUtils.isNotBlank(event.getPlatform())) {
      return event.getPlatform().trim().toLowerCase(Locale.ROOT);
    }
    return fallback;
  }

  private static void applyGitSnapshot(PipelinePrBO pr, GitPullRequest gitPr) {
    if (Objects.isNull(gitPr)) {
      return;
    }
    if (StringUtils.isNotBlank(gitPr.getTitle())) {
      pr.setTitle(gitPr.getTitle());
    }
    if (StringUtils.isNotBlank(gitPr.getDescription())) {
      pr.setDescription(gitPr.getDescription());
    }
    if (StringUtils.isNotBlank(gitPr.getAuthor())) {
      pr.setAuthor(gitPr.getAuthor());
    }
    if (StringUtils.isNotBlank(gitPr.getWebUrl())) {
      pr.setPrUrl(gitPr.getWebUrl());
    }
    if (Objects.nonNull(gitPr.getDraft())) {
      pr.setDraft(gitPr.getDraft());
    }
    if (StringUtils.isNotBlank(gitPr.getHeadSha())) {
      pr.setHeadSha(gitPr.getHeadSha());
    }
    if (StringUtils.isNotBlank(gitPr.getMergeCommitSha())) {
      pr.setMergeCommitSha(gitPr.getMergeCommitSha());
    }
    if (StringUtils.isNotBlank(gitPr.getMergedBy())) {
      pr.setMergedBy(gitPr.getMergedBy());
    }
    if (Objects.nonNull(gitPr.getMergedTime())) {
      pr.setMergedTime(gitPr.getMergedTime());
    }
    if (StringUtils.isNotBlank(gitPr.getClosedBy())) {
      pr.setClosedBy(gitPr.getClosedBy());
    }
    if (Objects.nonNull(gitPr.getClosedTime())) {
      pr.setClosedTime(gitPr.getClosedTime());
    }
  }

  private static String normalizeState(GitPullRequest gitPr) {
    if (Objects.isNull(gitPr)) {
      return PipelinePrBO.STATE_OPEN;
    }
    String state = upper(gitPr.getState());
    if (GitPullRequest.STATE_MERGED.equals(state) || Boolean.TRUE.equals(gitPr.getMerged())) {
      return PipelinePrBO.STATE_MERGED;
    }
    if (GitPullRequest.STATE_CLOSED.equals(state)) {
      return PipelinePrBO.STATE_CLOSED;
    }
    return PipelinePrBO.STATE_OPEN;
  }

  private static String normalizeEventState(String prState, Boolean merged) {
    if (Boolean.TRUE.equals(merged)) {
      return PipelinePrBO.STATE_MERGED;
    }
    String state = upper(prState);
    if (GitPullRequest.STATE_MERGED.equals(state)) {
      return PipelinePrBO.STATE_MERGED;
    }
    if (GitPullRequest.STATE_CLOSED.equals(state)) {
      return PipelinePrBO.STATE_CLOSED;
    }
    return PipelinePrBO.STATE_OPEN;
  }

  private void notifyMaster(PipelinePrBO pr, String executeType, ProcessStatus status,
      List<String> messages, boolean terminateHistory) {
    if (StringUtils.isBlank(pr.getPipelineHistoryId())) {
      log.info("pr has no pipeline history skip sync prId={} status={}", pr.getPrId(), status);
      return;
    }
    PrNodeSyncCommand command = new PrNodeSyncCommand();
    command.setHistoryId(pr.getPipelineHistoryId());
    command.setPrId(pr.getPrId());
    command.setServiceId(pr.getServiceId());
    command.setExecuteType(executeType);
    command.setStatus(status.getType());
    command.setMessageList(messages);
    command.setTerminateHistory(terminateHistory);
    try {
      masterCommand.syncPrNode(command);
    } catch (Exception e) {
      log.warn("sync pr node to master failed prId={} historyId={} error={}", pr.getPrId(),
          pr.getPipelineHistoryId(), safeMessage(e));
    }
  }

  private PrNodeSyncResult failResult(ProcessStatus status, String message) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(false);
    result.setStatus(status.getType());
    result.setMessage(message);
    result.setMessageList(Collections.singletonList(message));
    return result;
  }

  private PrNodeSyncResult waitingResult(PipelinePrBO pr, String message) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(false);
    result.setPrState(pr.getState());
    result.setMessage(message);
    result.setMessageList(Collections.singletonList(message));
    return result;
  }

  private static boolean isWindyMerged(PipelinePrBO pr) {
    return Objects.nonNull(pr) && StringUtils.isNotBlank(pr.getLastAction())
        && pr.getLastAction().startsWith(ACTION_WINDY_MERGE_PREFIX);
  }

  private static int requiredOf(PipelinePrBO pr) {
    Integer required = pr.getRequiredCrCount();
    return Objects.isNull(required) || required < 1 ? 1 : required;
  }

  private String currentUser() {
    try {
      return authService.getCurrentUserId();
    } catch (Exception e) {
      return null;
    }
  }

  private static String closedMessage(String operator, long time) {
    return "PR已被 " + defaultIfBlank(operator, "unknown") + " 关闭（动作：关闭PR，时间："
        + formatTime(time) + "）";
  }

  private static String mergedMessage(String operator, long time) {
    return "PR已被 " + defaultIfBlank(operator, "unknown") + " 在Git平台合并（动作：合并PR，时间："
        + formatTime(time) + "）";
  }

  private static String formatTime(long time) {
    return TIME_FORMATTER.format(Instant.ofEpochMilli(time));
  }

  private static String safeMessage(Throwable e) {
    if (Objects.isNull(e)) {
      return "unknown";
    }
    String message = StringUtils.isBlank(e.getMessage()) ? e.getClass().getSimpleName()
        : e.getMessage();
    return truncate(message, 180);
  }

  private static String truncate(String value, int maxLength) {
    if (Objects.isNull(value) || value.length() <= maxLength) {
      return value;
    }
    return value.substring(0, maxLength);
  }

  private static String upper(String value) {
    return StringUtils.isBlank(value) ? "" : value.trim().toUpperCase(Locale.ROOT);
  }

  private static String defaultIfBlank(String value, String defaultValue) {
    return StringUtils.isBlank(value) ? defaultValue : value;
  }

  private static String firstNonBlank(String... values) {
    if (Objects.isNull(values)) {
      return null;
    }
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }

  private static Long firstNonNull(Long first, Long second) {
    return Objects.nonNull(first) ? first : second;
  }

  private static class GitContext {
    private final String serviceId;
    private final GitAccessInfo accessInfo;
    private final IGitRepositoryHandler handler;
    private final String platform;
    private final String repoFullName;
    private final String targetBranch;

    private GitContext(String serviceId, GitAccessInfo accessInfo,
        IGitRepositoryHandler handler, String platform, String repoFullName,
        String targetBranch) {
      this.serviceId = serviceId;
      this.accessInfo = accessInfo;
      this.handler = handler;
      this.platform = platform;
      this.repoFullName = repoFullName;
      this.targetBranch = targetBranch;
    }
  }

  static class ReviewEvaluation {
    boolean approved;
    String reviewStatus;
    int approvedCount;
    String approvers;
    boolean hasChangesRequested;
  }
}
