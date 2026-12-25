package com.zj.pipeline.git.hook;

import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.BindBranchBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.pipeline.IBindBranchQueryRepository;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.pipeline.entity.enums.GitEventType;
import com.zj.pipeline.entity.enums.PipelineExecuteType;
import com.zj.pipeline.git.GitRepositoryResolver;
import com.zj.pipeline.service.PipelineService;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.ObjectProvider;

import javax.servlet.http.HttpServletRequest;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
@Slf4j
public abstract class AbstractWebhook implements IGitWebhook {

  private final GitRepositoryResolver repositoryResolver;
  private final PipelineService pipelineService;
  private final IBindBranchQueryRepository gitBindRepository;
  private final ISystemConfigQueryRepository systemConfigRepository;
  private final ObjectProvider<IGitPrEventHandler> prEventHandlerProvider;

  protected AbstractWebhook(GitRepositoryResolver repositoryResolver, PipelineService pipelineService,
                            IBindBranchQueryRepository gitBindRepository,
                            ISystemConfigQueryRepository systemConfigRepository,
                            ObjectProvider<IGitPrEventHandler> prEventHandlerProvider) {
    this.repositoryResolver = repositoryResolver;
    this.pipelineService = pipelineService;
    this.gitBindRepository = gitBindRepository;
    this.systemConfigRepository = systemConfigRepository;
    this.prEventHandlerProvider = prEventHandlerProvider;
  }

  @Override
  public GitWebhookEvent verifyAndParse(String rawBody, HttpServletRequest request) {
    return analyzeData(rawBody, request);
  }

  @Override
  public void handleEvent(GitWebhookEvent event) {
    if (Objects.isNull(event) || StringUtils.isBlank(event.getEventType())) {
      return;
    }
    if (Objects.equals(GitEventType.PUSH.getType(), event.getEventType())) {
      handlePushEvent(event);
      notifyPrPushEvent(event);
      return;
    }
    if (Objects.equals(GitEventType.PULL_REQUEST.getType(), event.getEventType())
        || Objects.equals(GitEventType.PULL_REQUEST_REVIEW.getType(), event.getEventType())) {
      IGitPrEventHandler handler = prEventHandlerProvider.getIfAvailable();
      if (Objects.isNull(handler)) {
        log.info("no pr webhook handler, ignore eventType={} action={} repo={}", event.getEventType(),
            event.getAction(), event.getRepoFullName());
        return;
      }
      handler.handlePrEvent(event);
    }
  }

  /**
   * 源分支push也要交给PR处理器：PR分支新提交需要取消旧PR流水线并重跑
   */
  protected void notifyPrPushEvent(GitWebhookEvent event) {
    if (StringUtils.isBlank(event.getBranch())) {
      return;
    }
    IGitPrEventHandler handler = prEventHandlerProvider.getIfAvailable();
    if (Objects.isNull(handler)) {
      return;
    }
    try {
      handler.handlePrEvent(event);
    } catch (Exception e) {
      log.error("handle pr push event error repo={} branch={}", event.getRepoFullName(),
          event.getBranch(), e);
    }
  }

  protected void handlePushEvent(GitWebhookEvent event) {
    if (StringUtils.isBlank(event.getBranch())
        || (StringUtils.isBlank(event.getRepository()) && StringUtils.isBlank(event.getRepoUrl())
        && StringUtils.isBlank(event.getRepoFullName()) && StringUtils.isBlank(event.getRepoName()))) {
      log.info("receive git push event but analyze data error");
      return;
    }
    MicroserviceBO microservice = repositoryResolver.resolve(event);
    if (Objects.isNull(microservice)) {
      log.info("can not find service by git repo={} fullName={}", event.getRepository(),
          event.getRepoFullName());
      return;
    }
    event.setRelatedServiceId(microservice.getServiceId());
    List<PipelineBO> pushPipelines = getServicePipelineByType(microservice, PipelineExecuteType.PUSH);
    if (CollectionUtils.isEmpty(pushPipelines)) {
      return;
    }

    pushPipelines.forEach(pipeline -> {
      try {
        List<BindBranchBO> gitBinds = listGitBinds(pipeline.getPipelineId());
        Optional<BindBranchBO> optional = gitBinds.stream().filter(BindBranchBO::getIsChoose)
            .filter(gitBind -> Objects.equals(gitBind.getGitBranch(), event.getBranch()))
            .findAny();
        if (optional.isPresent()) {
          pipelineService.execute(pipeline.getPipelineId());
          log.info("web hook trigger pipeline execute pipeline={}", pipeline.getPipelineId());
        }
      } catch (Exception e) {
        log.error("web hook trigger pipeline error pipeline={}", pipeline.getPipelineId(), e);
      }
    });
  }

  private List<PipelineBO> getServicePipelineByType(MicroserviceBO microservice,
                                                    PipelineExecuteType executeType) {
    List<PipelineBO> pipelines = pipelineService.getServicePipelines(microservice.getServiceId());
    if (CollectionUtils.isEmpty(pipelines)) {
      log.info("can not find pipelines serviceId={}", microservice.getServiceId());
      return Collections.emptyList();
    }

    List<PipelineBO> pushPipelines = pipelines.stream().filter(
            pipeline -> Objects.equals(executeType.getType(), pipeline.getExecuteType()))
        .collect(Collectors.toList());
    if (CollectionUtils.isEmpty(pushPipelines)) {
      log.info("not find pushed pipelines service={} serviceId={}", microservice.getServiceName(),
          microservice.getServiceId());
      return Collections.emptyList();
    }
    return pushPipelines;
  }

  public abstract GitWebhookEvent analyzeData(String rawBody, HttpServletRequest request);

  public GitAccessInfo getGitAccessInfo() {
    return systemConfigRepository.getGitAccess();
  }

  public String getPushSecret() {
    GitAccessInfo gitAccessInfo = getGitAccessInfo();
    return Objects.isNull(gitAccessInfo) ? null : gitAccessInfo.getPushSecret();
  }

  public List<BindBranchBO> listGitBinds(String pipelineId) {
    checkPipelineExist(pipelineId);
    return gitBindRepository.getPipelineRelatedBranches(pipelineId);
  }

  private void checkPipelineExist(String pipelineId) {
    PipelineBO pipelineBO = pipelineService.getPipeline(pipelineId);
    if (Objects.isNull(pipelineBO)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
  }

  protected String getBranchFromHookData(String ref) {
    if (StringUtils.isBlank(ref)) {
      return "";
    }
    String value = ref.trim();
    String headPrefix = "refs/heads/";
    if (value.startsWith(headPrefix)) {
      return value.substring(headPrefix.length());
    }
    String tagPrefix = "refs/tags/";
    if (value.startsWith(tagPrefix)) {
      return value.substring(tagPrefix.length());
    }
    int index = value.lastIndexOf("/");
    return index >= 0 ? value.substring(index + 1) : value;
  }
}
