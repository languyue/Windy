package com.zj.pipeline.git;

import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import com.zj.common.enums.GitType;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.git.IGitRepositoryHandler;
import com.zj.contract.model.pipeline.ServiceConfig;
import com.zj.contract.model.pipeline.ServiceContext;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.pipeline.ISystemConfigQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/3/10
 */

@Slf4j
@Component
public class RepositoryFactory {

  private final IMicroServiceQueryRepository serviceRepository;
  private final ISystemConfigQueryRepository systemConfigRepository;
  private final Map<String, IGitRepositoryHandler> repositoryHandlerMap;

  public RepositoryFactory(IMicroServiceQueryRepository serviceRepository, ISystemConfigQueryRepository systemConfigRepository, List<IGitRepositoryHandler> repositories) {
    this.serviceRepository = serviceRepository;
    this.systemConfigRepository = systemConfigRepository;
    repositoryHandlerMap = repositories.stream().collect(Collectors.toMap(IGitRepositoryHandler::gitType,
            handler -> handler));
  }

  public IGitRepositoryHandler getRepository(String gitType) {
    if (StringUtils.isBlank(gitType)) {
      log.info("git type is blank, can not find repository handler");
      throw new ApiException(ErrorCode.NOT_FIND_REPO_CONFIG);
    }
    return repositoryHandlerMap.entrySet().stream()
        .filter(entry -> entry.getKey().equalsIgnoreCase(gitType)).map(Map.Entry::getValue)
        .findFirst().orElseThrow(() -> new ApiException(ErrorCode.NOT_FIND_REPO_CONFIG));
  }

  public GitAccessInfo getServiceRepositoryAccessInfo(String serviceId) {
    MicroserviceBO service = checkServiceExist(serviceId);
    ServiceConfig serviceConfig = service.getServiceConfig();
    GitAccessInfo gitAccessInfo = Optional.ofNullable(serviceConfig)
            .map(ServiceConfig::getGitAccessInfo)
            .filter(access -> StringUtils.isNotBlank(access.getAccessToken()))
            .orElseGet(this::getSystemGitAccess);
    if (StringUtils.isBlank(gitAccessInfo.getGitType())) {
      gitAccessInfo.setGitType(getSystemGitType());
    }
    if (StringUtils.isBlank(gitAccessInfo.getGitDomain())) {
      log.info("git domain is blank serviceId={}", serviceId);
      throw new ApiException(ErrorCode.NOT_FIND_REPO_CONFIG);
    }
    ServiceContext serviceContext =
            Objects.isNull(serviceConfig) ? null : serviceConfig.getServiceContext();
    if (Objects.nonNull(serviceContext)) {
      gitAccessInfo.setMainBranch(serviceContext.getMainBranch());
    }
    gitAccessInfo.setGitUrl(service.getGitUrl());
    return gitAccessInfo;
  }

  /**
   * 获取系统级Git配置，未配置或缺少必要字段时返回明确错误码，前端据此引导用户去系统配置完善
   */
  private GitAccessInfo getSystemGitAccess() {
    GitAccessInfo gitAccessInfo = systemConfigRepository.getGitAccess();
    if (isSystemGitNotConfigured(gitAccessInfo)) {
      log.info("system git config is not configured");
      throw new ApiException(ErrorCode.SYSTEM_GIT_NOT_CONFIGURED);
    }
    return gitAccessInfo;
  }

  private String getSystemGitType() {
    GitAccessInfo gitAccessInfo = systemConfigRepository.getGitAccess();
    if (Objects.isNull(gitAccessInfo) || StringUtils.isBlank(gitAccessInfo.getGitType())) {
      log.info("system git type is not configured");
      throw new ApiException(ErrorCode.SYSTEM_GIT_NOT_CONFIGURED);
    }
    return gitAccessInfo.getGitType();
  }

  private boolean isSystemGitNotConfigured(GitAccessInfo gitAccessInfo) {
    if (Objects.isNull(gitAccessInfo)
            || StringUtils.isBlank(gitAccessInfo.getGitType())
            || StringUtils.isBlank(gitAccessInfo.getGitDomain())
            || StringUtils.isBlank(gitAccessInfo.getAccessToken())) {
      return true;
    }
    // GitHub/Gitea 访问仓库需要 owner，GitLab 可不配置
    return !GitType.Gitlab.name().equalsIgnoreCase(gitAccessInfo.getGitType())
            && StringUtils.isBlank(gitAccessInfo.getOwner());
  }

  private MicroserviceBO checkServiceExist(String serviceId) {
    MicroserviceBO serviceDetail = serviceRepository.queryServiceDetail(serviceId);
    if (Objects.isNull(serviceDetail)) {
      log.warn("can not find serviceId ={}", serviceId);
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }

    return serviceDetail;
  }
}
