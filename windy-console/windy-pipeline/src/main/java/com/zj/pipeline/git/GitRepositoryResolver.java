package com.zj.pipeline.git;

import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.git.hook.GitWebhookEvent;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * 根据Webhook事件中的仓库信息匹配Windy服务，兼容不同Git平台与协议的地址格式。
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class GitRepositoryResolver {

  private final IMicroServiceQueryRepository serviceRepository;

  public GitRepositoryResolver(IMicroServiceQueryRepository serviceRepository) {
    this.serviceRepository = serviceRepository;
  }

  public MicroserviceBO resolve(GitWebhookEvent event) {
    if (Objects.isNull(event)) {
      return null;
    }
    return resolve(event.getRepository(), event.getRepoUrl(), event.getRepoFullName(), event.getRepoName());
  }

  public MicroserviceBO resolve(String repository, String repoUrl, String repoFullName, String repoName) {
    String exactUrl = firstNonBlank(repository, repoUrl);
    if (StringUtils.isNotBlank(exactUrl)) {
      try {
        MicroserviceBO service = serviceRepository.getServiceByGitUrl(exactUrl);
        if (Objects.nonNull(service)) {
          return service;
        }
      } catch (Exception e) {
        log.debug("query service by git url failed, url={}", exactUrl);
      }
    }

    String eventFullName = GitRepositoryIdentity.normalizeFullName(
        firstNonBlank(repoFullName, GitRepositoryIdentity.fullNameFromUrl(repoUrl),
            GitRepositoryIdentity.fullNameFromUrl(repository)));
    String eventUrl = firstNonBlank(GitRepositoryIdentity.normalizeUrl(repoUrl),
        GitRepositoryIdentity.normalizeUrl(repository));
    String eventRepoName = GitRepositoryIdentity.repoNameFromUrl(
        firstNonBlank(repoName, repoUrl, repository));

    List<MicroserviceBO> services = serviceRepository.getAllServices();
    if (CollectionUtils.isEmpty(services)) {
      return null;
    }
    MicroserviceBO nameMatch = null;
    for (MicroserviceBO service : services) {
      String serviceUrl = service.getGitUrl();
      if (StringUtils.isBlank(serviceUrl)) {
        continue;
      }
      if (StringUtils.isNotBlank(eventUrl)
          && Objects.equals(eventUrl, GitRepositoryIdentity.normalizeUrl(serviceUrl))) {
        return service;
      }
      String serviceFullName = GitRepositoryIdentity.fullNameFromUrl(serviceUrl);
      if (StringUtils.isNotBlank(eventFullName) && Objects.equals(eventFullName, serviceFullName)) {
        return service;
      }
      if (Objects.isNull(nameMatch) && StringUtils.isNotBlank(eventRepoName)
          && Objects.equals(eventRepoName.toLowerCase(Locale.ROOT),
          GitRepositoryIdentity.repoNameFromUrl(serviceUrl))) {
        nameMatch = service;
      }
    }
    return nameMatch;
  }

  private static String firstNonBlank(String... values) {
    if (values == null) {
      return null;
    }
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }
}
