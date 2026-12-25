package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.GitPullRequest;
import com.zj.contract.interaction.git.GitPullRequestReview;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelinePrCommandRepository;
import com.zj.pipeline.git.GitRepositoryResolver;
import com.zj.pipeline.git.RepositoryFactory;
import com.zj.pipeline.git.hook.GitPrAction;
import com.zj.pipeline.git.hook.GitWebhookEvent;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

public class PrServiceTest {

  private IPipelinePrCommandRepository prRepository;
  private CodeChangeService codeChangeService;
  private RepositoryFactory repositoryFactory;
  private GitRepositoryResolver repositoryResolver;
  private PipelineService pipelineService;
  private IPipelineHistoryQueryRepository historyRepository;
  private IMasterApi masterInvoker;
  private IMasterCommand masterCommand;
  private IAuthService authService;
  private IGitRepositoryHandler handler;
  private PrService prService;

  @BeforeEach
  void setUp() {
    prRepository = mock(IPipelinePrCommandRepository.class);
    codeChangeService = mock(CodeChangeService.class);
    repositoryFactory = mock(RepositoryFactory.class);
    repositoryResolver = mock(GitRepositoryResolver.class);
    pipelineService = mock(PipelineService.class);
    historyRepository = mock(IPipelineHistoryQueryRepository.class);
    masterInvoker = mock(IMasterApi.class);
    masterCommand = mock(IMasterCommand.class);
    authService = mock(IAuthService.class);
    handler = mock(IGitRepositoryHandler.class);
    when(repositoryFactory.getServiceRepositoryAccessInfo("svc-1"))
        .thenReturn(accessInfo());
    when(repositoryFactory.getRepository("Github")).thenReturn(handler);
    when(handler.getRepositoryFullName(any())).thenReturn("owner/repo");
    when(authService.getCurrentUserId()).thenReturn("user-1");
    when(prRepository.updatePr(any())).thenReturn(true);
    prService = new PrService(prRepository, codeChangeService, repositoryFactory,
        repositoryResolver, pipelineService, historyRepository, masterInvoker, masterCommand,
        authService, new UniqueIdService());
  }

  @Test
  void buildPrDescriptionShouldUseTemplateAndRelation() {
    CodeChangeBO change = new CodeChangeBO();
    change.setChangeDesc("调整登录逻辑");
    change.setRelationId("12");
    change.setRelationType(1);
    change.setRelationName("登录需求");
    String description = PrService.buildPrDescription(change);
    assertEquals("## 变更说明\n调整登录逻辑\n\n## 关联需求/缺陷\n- 需求：登录需求（#12）",
        description);

    CodeChangeBO noRelation = new CodeChangeBO();
    noRelation.setChangeDesc("修复问题");
    assertTrue(PrService.buildPrDescription(noRelation).endsWith("- 无"));
  }

  @Test
  void buildTagNameShouldReplaceSlashWithDash() {
    String tagName = PrService.buildTagName(1700000000000L, "feature/a/b");
    assertTrue(tagName.matches("windy_\\d{14}_feature-a-b"), tagName);
  }

  @Test
  void evaluateReviewsShouldIgnoreAuthorCommentAndUseLatest() {
    List<GitPullRequestReview> reviews = Arrays.asList(
        review("alice", GitPullRequestReview.STATE_APPROVED, 100L),
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L),
        review("bob", GitPullRequestReview.STATE_COMMENTED, 200L),
        review("carol", GitPullRequestReview.STATE_CHANGES_REQUESTED, 100L),
        review("carol", GitPullRequestReview.STATE_APPROVED, 200L),
        review("dave", GitPullRequestReview.STATE_DISMISSED, 300L));
    GitPullRequest gitPr = gitPr(GitPullRequest.STATE_OPEN, false);
    PrService.ReviewEvaluation evaluation = PrService.evaluateReviews("alice", 2, gitPr,
        reviews);
    assertTrue(evaluation.approved);
    assertEquals(PipelinePrBO.REVIEW_APPROVED, evaluation.reviewStatus);
    assertEquals(2, evaluation.approvedCount);
    assertEquals("bob,carol", evaluation.approvers);
  }

  @Test
  void evaluateReviewsShouldBlockWhenUnresolvedChangesRequested() {
    List<GitPullRequestReview> reviews = Arrays.asList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L),
        review("carol", GitPullRequestReview.STATE_APPROVED, 100L),
        review("dave", GitPullRequestReview.STATE_CHANGES_REQUESTED, 150L));
    PrService.ReviewEvaluation evaluation = PrService.evaluateReviews("alice", 2,
        gitPr(GitPullRequest.STATE_OPEN, false), reviews);
    assertFalse(evaluation.approved);
    assertEquals(PipelinePrBO.REVIEW_CHANGES_REQUESTED, evaluation.reviewStatus);
    assertEquals(2, evaluation.approvedCount);
  }

  @Test
  void evaluateReviewsShouldNotApproveDraftOrInsufficient() {
    List<GitPullRequestReview> reviews = Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L));
    PrService.ReviewEvaluation pending = PrService.evaluateReviews("alice", 2,
        gitPr(GitPullRequest.STATE_OPEN, false), reviews);
    assertFalse(pending.approved);
    assertEquals(PipelinePrBO.REVIEW_PENDING, pending.reviewStatus);
    PrService.ReviewEvaluation draft = PrService.evaluateReviews("alice", 1,
        gitPr(GitPullRequest.STATE_OPEN, true), reviews);
    assertFalse(draft.approved);
  }

  @Test
  void syncPrReviewShouldReturnSuccessWhenApproved() {
    PipelinePrBO pr = pr(1);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(gitPr(GitPullRequest.STATE_OPEN,
        false));
    when(handler.listPullRequestReviews(anyInt(), any())).thenReturn(Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L)));

    PrNodeSyncResult result = prService.syncPrReview(request());

    assertTrue(result.isSuccess());
    assertEquals(ProcessStatus.SUCCESS.getType(), result.getStatus());
    assertFalse(result.isTerminateHistory());
    assertTrue(result.getMessage().contains("PR审核通过"));
    assertEquals(PipelinePrBO.REVIEW_APPROVED, pr.getReviewStatus());
  }

  @Test
  void syncPrReviewShouldStopHistoryWhenPrClosed() {
    PipelinePrBO pr = pr(1);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    GitPullRequest closed = gitPr(GitPullRequest.STATE_CLOSED, false);
    closed.setClosedBy("bob");
    closed.setClosedTime(1700000000123L);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(closed);

    PrNodeSyncResult result = prService.syncPrReview(request());

    assertTrue(result.isSuccess());
    assertEquals(ProcessStatus.STOP.getType(), result.getStatus());
    assertTrue(result.isTerminateHistory());
    assertTrue(result.getMessage().contains("bob"));
    assertTrue(result.getMessage().contains("关闭PR"));
  }

  @Test
  void mergePrShouldMergeAndCreateTagAndDeleteBranch() {
    PipelinePrBO pr = pr(1);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(gitPr(GitPullRequest.STATE_OPEN,
        false));
    when(handler.listPullRequestReviews(anyInt(), any())).thenReturn(Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L)));
    GitPullRequest merged = gitPr(GitPullRequest.STATE_MERGED, false);
    merged.setMerged(true);
    merged.setMergedBy("windy-bot");
    merged.setMergedTime(1700000000000L);
    merged.setMergeCommitSha("abc123");
    when(handler.mergePullRequest(eq(7), isNull(), isNull(), any())).thenReturn(merged);
    when(handler.listBranch(any())).thenReturn(Arrays.asList("feature/x", "main"));

    PrNodeSyncResult result = prService.mergePr(request());

    assertTrue(result.isSuccess());
    assertEquals(ProcessStatus.SUCCESS.getType(), result.getStatus());
    assertEquals("abc123", result.getMergeCommitSha());
    String expectedTag = PrService.buildTagName(1700000000000L, "feature/x");
    assertEquals(expectedTag, result.getTagName());
    verify(handler).mergePullRequest(eq(7), isNull(), isNull(), any());
    verify(handler).createTag(eq(expectedTag), eq("abc123"), any());
    verify(handler).deleteBranch(eq("feature/x"), any());
    assertEquals(PipelinePrBO.STATE_MERGED, pr.getState());
  }

  @Test
  void mergePrShouldFailWithoutMergeWhenCrNotApproved() {
    PipelinePrBO pr = pr(2);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(gitPr(GitPullRequest.STATE_OPEN,
        false));
    when(handler.listPullRequestReviews(anyInt(), any())).thenReturn(Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L)));

    PrNodeSyncResult result = prService.mergePr(request());

    assertFalse(result.isSuccess());
    assertEquals(ProcessStatus.FAIL.getType(), result.getStatus());
    assertTrue(result.getMessage().contains("CR"));
    verify(handler, never()).mergePullRequest(anyInt(), any(), any(), any());
    verify(handler, never()).createTag(anyString(), anyString(), any());
  }

  @Test
  void syncPushEventShouldStopOldRunAndRestartPipeline() {
    PipelinePrBO pr = pr(1);
    pr.setHeadSha("old-sha");
    pr.setPipelineHistoryId("old-history");
    when(prRepository.getPrByPlatformPr("github", "owner/repo", 7)).thenReturn(pr);
    PipelineHistoryBO running = new PipelineHistoryBO();
    running.setPipelineStatus(ProcessStatus.RUNNING.getType());
    when(historyRepository.getPipelineHistory("old-history")).thenReturn(running);
    PipelineBO pipeline = new PipelineBO();
    pipeline.setPipelineId("pipe-pr");
    pipeline.setPipelineName("svc-PR发布流水线");
    when(pipelineService.getServicePrPipeline("svc-1")).thenReturn(pipeline);
    when(pipelineService.executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"), eq("pr-1"),
        eq("bob"))).thenReturn("new-history");

    GitWebhookEvent event = GitWebhookEvent.builder()
        .platform("github")
        .gitType("Github")
        .eventType("pull_request")
        .action(GitPrAction.SYNCHRONIZED.name())
        .repoFullName("owner/repo")
        .prNumber(7)
        .headSha("new-sha")
        .operator("bob")
        .branch("feature/x")
        .draft(false)
        .build();
    prService.handlePrEvent(event);

    verify(masterInvoker).stopDispatch(any());
    verify(pipelineService).executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"),
        eq("pr-1"), eq("bob"));
    assertEquals("new-history", pr.getPipelineHistoryId());
    assertEquals("new-sha", pr.getHeadSha());
    ArgumentCaptor<PipelinePrBO> captor = ArgumentCaptor.forClass(PipelinePrBO.class);
    verify(prRepository, org.mockito.Mockito.atLeastOnce()).updatePr(captor.capture());
    assertTrue(captor.getAllValues().stream()
        .anyMatch(update -> "new-history".equals(update.getPipelineHistoryId())));
  }

  @Test
  void syncPrShouldTriggerPipelineWhenNoHistory() {
    PipelinePrBO pr = pr(1);
    pr.setPipelineHistoryId(null);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(gitPr(GitPullRequest.STATE_OPEN,
        false));
    when(handler.listPullRequestReviews(anyInt(), any())).thenReturn(Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L)));
    PipelineBO pipeline = new PipelineBO();
    pipeline.setPipelineId("pipe-pr");
    when(pipelineService.getServicePrPipeline("svc-1")).thenReturn(pipeline);
    when(pipelineService.executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"), eq("pr-1"),
        anyString())).thenReturn("new-history");

    prService.syncPr("pr-1");

    verify(pipelineService).executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"),
        eq("pr-1"), anyString());
  }

  @Test
  void syncPrShouldNotRetriggerPipelineWhenHistoryExists() {
    PipelinePrBO pr = pr(1);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(handler.getPullRequest(anyInt(), any())).thenReturn(gitPr(GitPullRequest.STATE_OPEN,
        false));
    when(handler.listPullRequestReviews(anyInt(), any())).thenReturn(Collections.singletonList(
        review("bob", GitPullRequestReview.STATE_APPROVED, 100L)));
    PipelineHistoryBO history = new PipelineHistoryBO();
    history.setPipelineStatus(ProcessStatus.SUCCESS.getType());
    when(historyRepository.getPipelineHistory("history-1")).thenReturn(history);

    prService.syncPr("pr-1");

    verify(pipelineService, never()).executePrPipeline(any(), anyString(), anyString(),
        anyString(), anyString());
  }

  @Test
  void retryStartPrPipelineShouldTriggerWhenNoHistory() {
    PipelinePrBO pr = pr(1);
    pr.setPipelineHistoryId(null);
    pr.setLastMessage("PR流水线触发失败：Read timed out");
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    PipelineBO pipeline = new PipelineBO();
    pipeline.setPipelineId("pipe-pr");
    when(pipelineService.getServicePrPipeline("svc-1")).thenReturn(pipeline);
    when(pipelineService.executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"), eq("pr-1"),
        eq("user-1"))).thenReturn("new-history");

    boolean retry = prService.retryStartPrPipeline("pr-1", "user-1", 1);

    assertFalse(retry);
    ArgumentCaptor<PipelinePrBO> captor = ArgumentCaptor.forClass(PipelinePrBO.class);
    verify(prRepository).updatePr(captor.capture());
    assertEquals("new-history", captor.getValue().getPipelineHistoryId());
    assertEquals("PR发布流水线已启动", captor.getValue().getLastMessage());
  }

  @Test
  void retryStartPrPipelineShouldSkipWhenHistoryExistsOrClosed() {
    PipelinePrBO pr = pr(1);
    PipelineHistoryBO history = new PipelineHistoryBO();
    history.setPipelineStatus(ProcessStatus.SUCCESS.getType());
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    when(historyRepository.getPipelineHistory("history-1")).thenReturn(history);
    assertFalse(prService.retryStartPrPipeline("pr-1", "user-1", 1));
    verify(pipelineService, never()).executePrPipeline(any(), anyString(), anyString(),
        anyString(), anyString());

    PipelinePrBO closed = pr(1);
    closed.setState(PipelinePrBO.STATE_CLOSED);
    closed.setPipelineHistoryId(null);
    when(prRepository.getPr("pr-2")).thenReturn(closed);
    assertFalse(prService.retryStartPrPipeline("pr-2", "user-1", 1));
    verify(pipelineService, never()).executePrPipeline(any(), anyString(), anyString(),
        anyString(), anyString());
  }

  @Test
  void retryStartPrPipelineShouldRequestNextRetryOnFailure() {
    PipelinePrBO pr = pr(1);
    pr.setPipelineHistoryId(null);
    when(prRepository.getPr("pr-1")).thenReturn(pr);
    PipelineBO pipeline = new PipelineBO();
    pipeline.setPipelineId("pipe-pr");
    when(pipelineService.getServicePrPipeline("svc-1")).thenReturn(pipeline);
    when(pipelineService.executePrPipeline(eq(pipeline), eq("svc-1"), eq("feature/x"), eq("pr-1"),
        eq("user-1"))).thenThrow(new RuntimeException("Read timed out"));

    assertTrue(prService.retryStartPrPipeline("pr-1", "user-1", 1));
    assertFalse(prService.retryStartPrPipeline("pr-1", "user-1", 3));
  }

  private GitAccessInfo accessInfo() {
    GitAccessInfo accessInfo = new GitAccessInfo();
    accessInfo.setGitType("Github");
    accessInfo.setGitDomain("https://api.github.com");
    accessInfo.setAccessToken("token");
    accessInfo.setOwner("owner");
    accessInfo.setGitUrl("https://github.com/owner/repo.git");
    accessInfo.setMainBranch("main");
    return accessInfo;
  }

  private PipelinePrBO pr(int requiredCrCount) {
    PipelinePrBO pr = new PipelinePrBO();
    pr.setPrId("pr-1");
    pr.setServiceId("svc-1");
    pr.setPlatform("github");
    pr.setRepoFullName("owner/repo");
    pr.setPrNumber(7);
    pr.setState(PipelinePrBO.STATE_OPEN);
    pr.setRequiredCrCount(requiredCrCount);
    pr.setApprovedCount(0);
    pr.setSourceBranch("feature/x");
    pr.setTargetBranch("main");
    pr.setAuthor("alice");
    pr.setHeadSha("old-sha");
    pr.setPipelineHistoryId("history-1");
    pr.setCreateTag(true);
    pr.setDeleteSourceBranch(true);
    return pr;
  }

  private GitPullRequest gitPr(String state, boolean draft) {
    GitPullRequest gitPr = new GitPullRequest();
    gitPr.setNumber(7);
    gitPr.setTitle("feature/x");
    gitPr.setDescription("desc");
    gitPr.setSourceBranch("feature/x");
    gitPr.setTargetBranch("main");
    gitPr.setRepoFullName("owner/repo");
    gitPr.setAuthor("alice");
    gitPr.setState(state);
    gitPr.setDraft(draft);
    gitPr.setHeadSha("old-sha");
    return gitPr;
  }

  private GitPullRequestReview review(String reviewer, String state, long submittedAt) {
    GitPullRequestReview review = new GitPullRequestReview();
    review.setReviewer(reviewer);
    review.setState(state);
    review.setSubmittedAt(submittedAt);
    return review;
  }

  private PrNodeRequest request() {
    PrNodeRequest request = new PrNodeRequest();
    request.setPrId("pr-1");
    request.setServiceId("svc-1");
    request.setHistoryId("history-1");
    request.setOperator("user-1");
    return request;
  }
}
