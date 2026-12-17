package com.zj.pipeline.git;

import com.baomidou.mybatisplus.core.toolkit.StringUtils;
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
    GitAccessInfo gitAccessInfo = Optional.ofNullable(service.getServiceConfig())
            .map(ServiceConfig::getGitAccessInfo).filter(access -> StringUtils.isNotBlank(access.getAccessToken()))
            .orElseGet(systemConfigRepository::getGitAccess);
    if (StringUtils.isBlank(gitAccessInfo.getGitType())) {
      gitAccessInfo.setGitType(systemConfigRepository.getGitAccess().getGitType());
    }
    ServiceContext serviceContext = service.getServiceConfig().getServiceContext();
    if (Objects.nonNull(serviceContext)) {
      gitAccessInfo.setMainBranch(serviceContext.getMainBranch());
    }
    gitAccessInfo.setGitUrl(service.getGitUrl());
    return gitAccessInfo;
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
