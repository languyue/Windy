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
import com.zj.pipeline.entity.vo.GithubCommitVo;
import com.zj.pipeline.entity.vo.GithubRepositoryVo;
import com.zj.pipeline.service.PipelineService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import javax.servlet.http.HttpServletRequest;
import java.util.Objects;
import java.util.concurrent.Executor;

@Slf4j
@Component
public class GithubWebHook extends AbstractWebhook {

    protected GithubWebHook(IMicroServiceQueryRepository serviceRepository, PipelineService pipelineService, @Qualifier(
            "webHookExecutorPool") Executor executorService, IBindBranchQueryRepository gitBindRepository,
                            ISystemConfigQueryRepository systemConfigRepository) {
        super(serviceRepository, pipelineService, executorService, gitBindRepository, systemConfigRepository);
    }

    @Override
    public GitPushResultVo analyzeData(String data, HttpServletRequest request) {
        if (!checkSignature(data, request)) {
            log.warn("github webhook signature verification failed");
            throw new ApiException(ErrorCode.WEBHOOK_SIGNATURE_INVALID);
        }
        GithubCommitVo githubCommit = ContractJson.read(data, GithubCommitVo.class);
        if (Objects.isNull(githubCommit) || Objects.isNull(githubCommit.getRepository()) || CollectionUtils.isEmpty(githubCommit.getCommits())){
            log.info("can not find github commit event, not handle current web hook");
            return null;
        }
        GithubRepositoryVo repository = githubCommit.getRepository();
        String branch = getBranchFromHookData(githubCommit.getRef());
        return GitPushResultVo.builder().repository(repository.getRepository())
                .gitType(PlatformEnum.github.name())
                .branch(branch)
                .eventType(GitEventType.PUSH.getType()).build();
    }

    private boolean checkSignature(String data, HttpServletRequest request) {
        GitAccessInfo gitAccessInfo = getGitAccessInfo();
        String secret = Objects.isNull(gitAccessInfo) ? null : gitAccessInfo.getPushSecret();
        return WebhookSignatureVerifier.verifyGithub(data, request, secret);
    }

    @Override
    public String platform() {
        return PlatformEnum.github.name();
    }
}
