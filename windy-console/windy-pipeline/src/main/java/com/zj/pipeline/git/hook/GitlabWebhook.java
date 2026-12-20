package com.zj.pipeline.git.hook;

import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.entity.enums.PlatformEnum;
import com.zj.pipeline.entity.vo.GitPushResultVo;
import com.zj.pipeline.entity.vo.GitlabBaseEventVo;
import com.zj.pipeline.entity.vo.GitlabCommitVo;
import com.zj.pipeline.service.PipelineService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.concurrent.Executor;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
@Slf4j
@Component
public class GitlabWebhook extends AbstractWebhook {

  public static final String PUSH_EVENT_NAME = "push";

  public GitlabWebhook(IMicroServiceQueryRepository serviceRepository, PipelineService pipelineService,
                       @Qualifier("webHookExecutorPool") Executor executorService,
                       IBindBranchQueryRepository gitBindRepository, ISystemConfigQueryRepository systemConfigRepository) {
    super(serviceRepository, pipelineService, executorService, gitBindRepository, systemConfigRepository);
  }

  @Override
  public GitPushResultVo analyzeData(String data, HttpServletRequest request) {
    if (!checkSecret(request)) {
      log.warn("gitlab webhook token verification failed");
      throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
    }

    GitlabBaseEventVo gitEvent = ContractJson.read(data, GitlabBaseEventVo.class);
    if (Objects.isNull(gitEvent) || Objects.isNull(gitEvent.getProject())) {
      return null;
    }
    GitlabBaseEventVo.GitProject gitProject = gitEvent.getProject();
    if (!Objects.equals(gitEvent.getEventType(), PUSH_EVENT_NAME)){
      return null;
    }
    GitlabCommitVo gitlabCommitVo = ContractJson.read(data, GitlabCommitVo.class);
    if (Objects.isNull(gitlabCommitVo) || Objects.isNull(gitlabCommitVo.getRef())) {
      return null;
    }
    String branch = getBranchFromHookData(gitlabCommitVo.getRef());
    log.info("get repository name={} branch name={}", gitProject.getName(), branch);
    return GitPushResultVo.builder().repository(gitProject.getGitUrl()).eventType(gitEvent.getEventType()).branch(branch).build();
  }


  private boolean checkSecret(HttpServletRequest request) {
    GitAccessInfo gitAccess = getGitAccessInfo();
    String secret = Objects.isNull(gitAccess) ? null : gitAccess.getPushSecret();
    return WebhookSignatureVerifier.verifyGitlab(request, secret);
  }

  @Override
  public String platform() {
    return PlatformEnum.gitlab.name();
  }
}
