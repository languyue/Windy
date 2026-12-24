package com.zj.pipeline.git.hook;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.pipeline.git.GitRepositoryResolver;
import com.zj.pipeline.service.PipelineService;
import java.nio.charset.StandardCharsets;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mock.web.MockHttpServletRequest;

/**
 * Git各平台Webhook事件解析与验签测试。
 *
 * @author guyuelan
 */
public class GitWebhookParsingTest {

  private static final String SECRET = "webhook-secret";

  private GithubWebHook githubWebHook;
  private GitlabWebhook gitlabWebhook;
  private GiteaWebhook giteaWebhook;

  @SuppressWarnings("unchecked")
  @BeforeEach
  void setUp() {
    GitRepositoryResolver resolver = mock(GitRepositoryResolver.class);
    PipelineService pipelineService = mock(PipelineService.class);
    IBindBranchQueryRepository bindRepository = mock(IBindBranchQueryRepository.class);
    ISystemConfigQueryRepository systemConfigRepository = mock(ISystemConfigQueryRepository.class);
    GitAccessInfo accessInfo = new GitAccessInfo();
    accessInfo.setPushSecret(SECRET);
    when(systemConfigRepository.getGitAccess()).thenReturn(accessInfo);
    ObjectProvider<IGitPrEventHandler> provider = mock(ObjectProvider.class);
    githubWebHook = new GithubWebHook(resolver, pipelineService, bindRepository, systemConfigRepository,
        provider);
    gitlabWebhook = new GitlabWebhook(resolver, pipelineService, bindRepository,
        systemConfigRepository, provider);
    giteaWebhook = new GiteaWebhook(resolver, pipelineService, bindRepository, systemConfigRepository,
        provider);
  }

  @Test
  void githubPullRequestMergedEventShouldBeParsed() {
    String payload = "{"
        + "\"action\":\"closed\","
        + "\"repository\":{\"full_name\":\"Owner/Repo\",\"clone_url\":\"https://github.com/Owner/Repo.git\",\"name\":\"Repo\"},"
        + "\"sender\":{\"login\":\"reviewer1\"},"
        + "\"pull_request\":{"
        + "\"number\":12,\"title\":\"feat: pr\",\"body\":\"desc\",\"state\":\"closed\","
        + "\"merged\":true,\"draft\":false,\"html_url\":\"https://github.com/Owner/Repo/pull/12\","
        + "\"user\":{\"login\":\"author1\"},\"merge_commit_sha\":\"abc123\","
        + "\"head\":{\"ref\":\"feature/a\",\"sha\":\"head123\"},\"base\":{\"ref\":\"main\"}"
        + "}}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-GitHub-Event", "pull_request");
    request.addHeader("X-GitHub-Delivery", "delivery-1");
    request.addHeader("X-Hub-Signature-256", "sha256=" + hmacHex(payload));

    GitWebhookEvent event = githubWebHook.verifyAndParse(payload, request);

    assertEquals("github", event.getPlatform());
    assertEquals("pull_request", event.getEventType());
    assertEquals(GitPrAction.MERGED.name(), event.getAction());
    assertEquals("owner/repo", event.getRepoFullName());
    assertEquals(Integer.valueOf(12), event.getPrNumber());
    assertEquals("feature/a", event.getBranch());
    assertEquals("main", event.getTargetBranch());
    assertEquals("MERGED", event.getPrState());
    assertEquals("head123", event.getHeadSha());
    assertEquals("abc123", event.getMergeCommitSha());
    assertEquals("reviewer1", event.getOperator());
    assertEquals("author1", event.getPrAuthor());
    assertEquals("delivery-1", event.getDeliveryId());
  }

  @Test
  void githubPullRequestReviewEventShouldBeParsed() {
    String payload = "{"
        + "\"action\":\"submitted\","
        + "\"repository\":{\"full_name\":\"Owner/Repo\",\"clone_url\":\"https://github.com/Owner/Repo.git\"},"
        + "\"sender\":{\"login\":\"reviewer1\"},"
        + "\"review\":{\"state\":\"approved\",\"user\":{\"login\":\"reviewer1\"}},"
        + "\"pull_request\":{\"number\":15,\"title\":\"feat\",\"state\":\"open\",\"merged\":false,"
        + "\"head\":{\"ref\":\"feature/b\",\"sha\":\"h2\"},\"base\":{\"ref\":\"main\"}}"
        + "}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-GitHub-Event", "pull_request_review");
    request.addHeader("X-Hub-Signature-256", "sha256=" + hmacHex(payload));

    GitWebhookEvent event = githubWebHook.verifyAndParse(payload, request);

    assertEquals("pull_request_review", event.getEventType());
    assertEquals(GitPrAction.REVIEW_SUBMITTED.name(), event.getAction());
    assertEquals("reviewer1", event.getReviewer());
    assertEquals("APPROVED", event.getReviewState());
    assertEquals(Integer.valueOf(15), event.getPrNumber());
  }

  @Test
  void githubPushBranchWithSlashShouldKeepFullName() {
    String payload = "{"
        + "\"ref\":\"refs/heads/feature/x\",\"after\":\"sha1\","
        + "\"deleted\":false,"
        + "\"commits\":[{\"message\":\"m\"}],"
        + "\"repository\":{\"full_name\":\"Owner/Repo\",\"clone_url\":\"https://github.com/Owner/Repo.git\"},"
        + "\"sender\":{\"login\":\"dev1\"}"
        + "}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-GitHub-Event", "push");
    request.addHeader("X-Hub-Signature-256", "sha256=" + hmacHex(payload));

    GitWebhookEvent event = githubWebHook.verifyAndParse(payload, request);

    assertEquals("push", event.getEventType());
    assertEquals("feature/x", event.getBranch());
    assertEquals("owner/repo", event.getRepoFullName());
  }

  @Test
  void githubInvalidSignatureShouldThrow() {
    String payload = "{\"ref\":\"refs/heads/main\"}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-GitHub-Event", "push");
    request.addHeader("X-Hub-Signature-256", "sha256=invalid");

    ApiException exception = assertThrows(ApiException.class,
        () -> githubWebHook.verifyAndParse(payload, request));
    assertEquals(ErrorCode.WEBHOOK_SIGNATURE_INVALID.getCode(), exception.getCode());
  }

  @Test
  void gitlabMergeRequestEventShouldBeParsed() {
    String payload = "{"
        + "\"object_kind\":\"merge_request\","
        + "\"user\":{\"username\":\"reviewer1\"},"
        + "\"project\":{\"name\":\"Repo\",\"path_with_namespace\":\"Group/Sub/Repo\","
        + "\"git_http_url\":\"https://gitlab.example.com/Group/Sub/Repo.git\"},"
        + "\"object_attributes\":{\"iid\":7,\"title\":\"feat\",\"description\":\"d\","
        + "\"state\":\"opened\",\"action\":\"open\",\"draft\":false,"
        + "\"source_branch\":\"feature/g\",\"target_branch\":\"main\","
        + "\"url\":\"https://gitlab.example.com/Group/Sub/Repo/-/merge_requests/7\","
        + "\"last_commit\":{\"id\":\"gsha\"}}"
        + "}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitlab-Token", SECRET);
    request.addHeader("X-Gitlab-Event-UUID", "gl-delivery-1");

    GitWebhookEvent event = gitlabWebhook.verifyAndParse(payload, request);

    assertEquals("gitlab", event.getPlatform());
    assertEquals("pull_request", event.getEventType());
    assertEquals(GitPrAction.OPENED.name(), event.getAction());
    assertEquals("group/sub/repo", event.getRepoFullName());
    assertEquals(Integer.valueOf(7), event.getPrNumber());
    assertEquals("feature/g", event.getBranch());
    assertEquals("gsha", event.getHeadSha());
    assertEquals("reviewer1", event.getOperator());
    assertEquals("gl-delivery-1", event.getDeliveryId());
  }

  @Test
  void gitlabApprovedEventShouldBeReviewSubmitted() {
    String payload = "{"
        + "\"object_kind\":\"merge_request\","
        + "\"user\":{\"username\":\"reviewer2\"},"
        + "\"project\":{\"path_with_namespace\":\"group/repo\"},"
        + "\"object_attributes\":{\"iid\":8,\"state\":\"opened\",\"action\":\"approved\","
        + "\"source_branch\":\"feature/g\",\"target_branch\":\"main\"}"
        + "}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitlab-Token", SECRET);

    GitWebhookEvent event = gitlabWebhook.verifyAndParse(payload, request);

    assertEquals("pull_request_review", event.getEventType());
    assertEquals(GitPrAction.REVIEW_SUBMITTED.name(), event.getAction());
    assertEquals("reviewer2", event.getReviewer());
    assertEquals("APPROVED", event.getReviewState());
  }

  @Test
  void giteaPullRequestEventShouldBeParsed() {
    String payload = "{"
        + "\"action\":\"closed\","
        + "\"number\":3,"
        + "\"repository\":{\"name\":\"Repo\",\"full_name\":\"Owner/Repo\","
        + "\"clone_url\":\"https://gitea.example.com/Owner/Repo.git\"},"
        + "\"sender\":{\"login\":\"reviewer3\"},"
        + "\"pull_request\":{\"number\":3,\"title\":\"feat\",\"body\":\"d\",\"state\":\"closed\","
        + "\"merged\":true,\"merge_commit_sha\":\"msha\",\"html_url\":\"https://gitea.example.com/Owner/Repo/pulls/3\","
        + "\"user\":{\"login\":\"author3\"},\"head\":{\"ref\":\"feature/t\",\"sha\":\"tsha\"},"
        + "\"base\":{\"ref\":\"main\"}}"
        + "}";
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader("X-Gitea-Event", "pull_request");
    request.addHeader("X-Gitea-Delivery", "gitea-delivery-1");
    request.addHeader("X-Gitea-Signature", hmacHex(payload));

    GitWebhookEvent event = giteaWebhook.verifyAndParse(payload, request);

    assertEquals("gitea", event.getPlatform());
    assertEquals("pull_request", event.getEventType());
    assertEquals(GitPrAction.MERGED.name(), event.getAction());
    assertEquals("owner/repo", event.getRepoFullName());
    assertEquals(Integer.valueOf(3), event.getPrNumber());
    assertEquals("MERGED", event.getPrState());
    assertEquals("msha", event.getMergeCommitSha());
    assertEquals("reviewer3", event.getOperator());
    assertTrue("https://gitea.example.com/Owner/Repo.git".equalsIgnoreCase(event.getRepoUrl()));
  }

  private static String hmacHex(String payload) {
    try {
      Mac mac = Mac.getInstance("HmacSHA256");
      mac.init(new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
      byte[] hash = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder(hash.length * 2);
      for (byte b : hash) {
        hex.append(Character.forDigit((b >> 4) & 0xF, 16));
        hex.append(Character.forDigit(b & 0xF, 16));
      }
      return hex.toString();
    } catch (Exception e) {
      throw new IllegalStateException(e);
    }
  }
}
