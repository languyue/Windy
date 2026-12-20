package com.zj.pipeline.git.hook;

import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.entity.enums.GitEventType;
import com.zj.pipeline.entity.enums.PlatformEnum;
import com.zj.pipeline.entity.vo.GitPushResultVo;
import com.zj.pipeline.entity.vo.GiteaHookVo;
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
public class GiteaWebhook extends AbstractWebhook {

  public GiteaWebhook(IMicroServiceQueryRepository serviceRepository, PipelineService pipelineService,
                      @Qualifier("webHookExecutorPool") Executor executorService,
                      IBindBranchQueryRepository gitBindRepository, ISystemConfigQueryRepository systemConfigRepository) {
    super(serviceRepository, pipelineService, executorService, gitBindRepository, systemConfigRepository);
  }

  @Override
  public String platform() {
    return PlatformEnum.gitea.name();
  }

  @Override
  public GitPushResultVo analyzeData(String data, HttpServletRequest request) {
    if (!checkSecret(data, request)) {
      log.warn("gitea webhook secret verification failed");
      throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
    }
    GiteaHookVo giteaHookVo = ContractJson.read(data, GiteaHookVo.class);
    if (Objects.isNull(giteaHookVo) || Objects.isNull(giteaHookVo.getRepository())) {
      return null;
    }
    String name = giteaHookVo.getRepository().getName();
    String branch = getBranchFromHookData(giteaHookVo.getRef());
    log.info("get repository name={} branch name={}", name, branch);
    return GitPushResultVo.builder().repository(name).branch(branch).gitType(PlatformEnum.gitea.name())
            .eventType(GitEventType.PUSH.getType()).build();
  }

  private boolean checkSecret(String data, HttpServletRequest request) {
    GitAccessInfo gitAccessInfo = getGitAccessInfo();
    String secret = Objects.isNull(gitAccessInfo) ? null : gitAccessInfo.getPushSecret();
    return WebhookSignatureVerifier.verifyGitea(data, request, secret);
  }
}
