package com.zj.pipeline.service;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.event.CodePushedEvent;
import com.zj.contract.interaction.git.CommitMessage;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.WebhookDeliveryBO;
import com.zj.domain.repository.pipeline.IBindBranchCommandRepository;
import com.zj.domain.repository.pipeline.ICodeChangeQueryRepository;
import com.zj.domain.repository.pipeline.IWebhookDeliveryCommandRepository;
import com.zj.pipeline.entity.enums.GitEventType;
import com.zj.pipeline.git.RepositoryFactory;
import com.zj.pipeline.git.hook.GitWebhookEvent;
import com.zj.pipeline.git.hook.IGitWebhook;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;

import javax.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2021/10/15
 */
@Slf4j
@Service
public class GitBindService {

    private static final String DELIVERY_STATUS_RECEIVED = "RECEIVED";
    private static final String DELIVERY_STATUS_PROCESSED = "PROCESSED";
    private static final String DELIVERY_STATUS_FAILED = "FAILED";
    private static final int MAX_MESSAGE_LENGTH = 500;

    private final PipelineService pipelineService;
    private final RepositoryFactory repositoryFactory;
    private final UniqueIdService uniqueIdService;
    private final IBindBranchCommandRepository gitBindRepository;
    private final ICodeChangeQueryRepository codeChangeRepository;
    private final IWebhookDeliveryCommandRepository webhookDeliveryRepository;
    private final Map<String, IGitWebhook> webhookMap;
    private final ApplicationEventPublisher eventPublisher;
    private final Executor executorService;

    public GitBindService(PipelineService pipelineService, RepositoryFactory repositoryFactory,
                          UniqueIdService uniqueIdService, IBindBranchCommandRepository gitBindRepository,
                          ICodeChangeQueryRepository codeChangeRepository,
                          IWebhookDeliveryCommandRepository webhookDeliveryRepository,
                          List<IGitWebhook> webhooks, ApplicationEventPublisher eventPublisher,
                          @Qualifier("webHookExecutorPool") Executor executorService) {
        this.pipelineService = pipelineService;
        this.repositoryFactory = repositoryFactory;
        this.uniqueIdService = uniqueIdService;
        this.gitBindRepository = gitBindRepository;
        this.codeChangeRepository = codeChangeRepository;
        this.webhookDeliveryRepository = webhookDeliveryRepository;
        webhookMap = webhooks.stream().collect(Collectors.toMap(IGitWebhook::platform, webhook -> webhook));
        this.eventPublisher = eventPublisher;
        this.executorService = executorService;
    }

    public String createGitBind(BindBranchBO bindBranchBO) {
        List<BindBranchBO> bindDtoList = listGitBinds(bindBranchBO.getPipelineId());
        Optional<BindBranchBO> optional = bindDtoList.stream()
                .filter(gitBind -> Objects.equals(gitBind.getGitBranch(), bindBranchBO.getGitBranch()))
                .findAny();
        if (optional.isPresent()) {
            throw new ApiException(ErrorCode.BRANCH_ALREADY_BIND);
        }

        bindBranchBO.setBindId(uniqueIdService.getUniqueId());
        boolean result = gitBindRepository.saveGitBranch(bindBranchBO);
        return result ? bindBranchBO.getBindId() : "";
    }

    public List<BindBranchBO> listGitBinds(String pipelineId) {
        checkPipelineExist(pipelineId);
        return gitBindRepository.getPipelineRelatedBranches(pipelineId);
    }

    @Transactional
    public Boolean updateGitBind(BindBranchBO bindBranchBO) {
        checkPipelineExist(bindBranchBO.getPipelineId());

        //解绑其他分支
        List<BindBranchBO> branches = gitBindRepository.getPipelineRelatedBranches(
                bindBranchBO.getPipelineId());
        List<String> unbindBranches = branches.stream().filter(
                        branch -> branch.getIsChoose() && !Objects.equals(branch.getGitBranch(),
                                bindBranchBO.getGitBranch())).map(BindBranchBO::getBindId)
                .collect(Collectors.toList());
        if (CollectionUtils.isNotEmpty(unbindBranches)) {
            gitBindRepository.batchUnbindBranches(unbindBranches);
        }

        BindBranchBO gitBind = getGitBind(bindBranchBO.getBindId());
        if (Objects.isNull(gitBind)) {
            throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE_GIT_BIND);
        }
        return gitBindRepository.updateGitBranch(bindBranchBO);
    }

    private BindBranchBO getGitBind(String bindId) {
        return gitBindRepository.getGitBranch(bindId);
    }

    public Boolean deleteGitBind(String pipelineId, String bindId) {
        checkPipelineExist(pipelineId);
        return gitBindRepository.deleteGitBranch(bindId);
    }

    private void checkPipelineExist(String pipelineId) {
        PipelineBO pipelineBO = pipelineService.getPipeline(pipelineId);
        if (Objects.isNull(pipelineBO)) {
            throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
        }
    }

    public boolean notifyHook(String platform, HttpServletRequest request) {
        IGitWebhook gitWebhook = webhookMap.get(platform);
        if (Objects.isNull(gitWebhook)) {
            log.warn("unsupported git webhook platform={}", platform);
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        String rawBody = getRawBody(request);
        GitWebhookEvent event = gitWebhook.verifyAndParse(rawBody, request);
        if (Objects.isNull(event)) {
            return true;
        }
        if (StringUtils.isBlank(event.getPlatform())) {
            event.setPlatform(platform);
        }
        String deliveryId = event.getDeliveryId();
        if (StringUtils.isNotBlank(deliveryId)) {
            boolean firstDelivery = recordDelivery(event);
            if (!firstDelivery) {
                log.info("duplicate git webhook delivery ignored platform={} deliveryId={}",
                        event.getPlatform(), deliveryId);
                return true;
            }
        }
        try {
            executorService.execute(() -> processWebhookEvent(gitWebhook, event));
        } catch (RuntimeException e) {
            log.error("submit git webhook event error platform={} deliveryId={}",
                    event.getPlatform(), deliveryId, e);
            updateDeliveryStatus(event, DELIVERY_STATUS_FAILED, "submit task rejected");
            throw new ApiException(ErrorCode.ERROR);
        }
        return true;
    }

    /**
     * 记录投递ID，首次投递返回true；已存在的失败投递允许重新处理
     */
    private boolean recordDelivery(GitWebhookEvent event) {
        String platform = event.getPlatform();
        String deliveryId = event.getDeliveryId();
        WebhookDeliveryBO delivery = new WebhookDeliveryBO();
        delivery.setDeliveryId(deliveryId);
        delivery.setPlatform(platform);
        delivery.setEventType(event.getEventType());
        delivery.setStatus(DELIVERY_STATUS_RECEIVED);
        if (webhookDeliveryRepository.saveIfAbsent(delivery)) {
            return true;
        }
        WebhookDeliveryBO existing = webhookDeliveryRepository.getByDeliveryId(platform, deliveryId);
        if (Objects.nonNull(existing) && DELIVERY_STATUS_FAILED.equals(existing.getStatus())) {
            return webhookDeliveryRepository.updateStatus(platform, deliveryId,
                    DELIVERY_STATUS_RECEIVED, null);
        }
        return false;
    }

    private void processWebhookEvent(IGitWebhook gitWebhook, GitWebhookEvent event) {
        try {
            gitWebhook.handleEvent(event);
            updateProcessStatusIfNeed(event);
            updateDeliveryStatus(event, DELIVERY_STATUS_PROCESSED, "ok");
        } catch (Exception e) {
            log.error("process git webhook event error platform={} eventType={} repo={}",
                    event.getPlatform(), event.getEventType(), event.getRepoFullName(), e);
            updateDeliveryStatus(event, DELIVERY_STATUS_FAILED, truncate(e.getMessage()));
        }
    }

    private void updateDeliveryStatus(GitWebhookEvent event, String status, String message) {
        if (Objects.isNull(event) || StringUtils.isBlank(event.getDeliveryId())
                || StringUtils.isBlank(event.getPlatform())) {
            return;
        }
        try {
            webhookDeliveryRepository.updateStatus(event.getPlatform(), event.getDeliveryId(), status,
                    message);
        } catch (Exception e) {
            log.warn("update webhook delivery status error deliveryId={}", event.getDeliveryId(), e);
        }
    }

    private String getRawBody(HttpServletRequest request) {
        try {
            return StreamUtils.copyToString(request.getInputStream(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("read git webhook body error");
            return "";
        }
    }

    private void updateProcessStatusIfNeed(GitWebhookEvent event) {
        try {
            if (Objects.nonNull(event)
                    && Objects.equals(event.getEventType(), GitEventType.PUSH.getType())
                    && StringUtils.isNotBlank(event.getRelatedServiceId())) {
                List<CodeChangeBO> codeChanges =
                        codeChangeRepository.getServiceChanges(event.getRelatedServiceId());
                //只宣告哪些关联资源随本次推送进入研发中，状态怎么变由业务域自己决定
                Map<Integer, List<String>> relationMap = codeChanges.stream()
                        .collect(Collectors.groupingBy(CodeChangeBO::getRelationType,
                                Collectors.mapping(CodeChangeBO::getRelationId, Collectors.toList())));
                CodePushedEvent pushedEvent = new CodePushedEvent();
                pushedEvent.setServiceId(event.getRelatedServiceId());
                pushedEvent.setRelationMap(relationMap);
                eventPublisher.publishEvent(pushedEvent);
            }
        } catch (Exception e) {
            log.info("update status error, after code push", e);
        }
    }

    private static String truncate(String message) {
        if (message == null) {
            return null;
        }
        return message.length() <= MAX_MESSAGE_LENGTH ? message : message.substring(0, MAX_MESSAGE_LENGTH);
    }

    public List<String> getServiceBranch(String serviceId) {
        GitAccessInfo gitAccessInfo = repositoryFactory.getServiceRepositoryAccessInfo(serviceId);
        IGitRepositoryHandler repository = repositoryFactory.getRepository(gitAccessInfo.getGitType());
        return repository.listBranch(gitAccessInfo);
    }

    public List<CommitMessage> getBranchCommits(String serviceId, String branchName) {
        GitAccessInfo gitAccessInfo = repositoryFactory.getServiceRepositoryAccessInfo(serviceId);
        IGitRepositoryHandler repository = repositoryFactory.getRepository(gitAccessInfo.getGitType());
        return repository.getBranchCommits(branchName, gitAccessInfo);
    }
}
