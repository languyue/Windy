package com.zj.pipeline.git;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.pipeline.git.hook.GitWebhookEvent;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Webhook 仓库到 Windy 服务的匹配优先级回归：精确地址 > 归一化地址 > 仓库全名 > 仓库名。
 *
 * @author guyuelan
 */
public class GitRepositoryResolverTest {

  private IMicroServiceQueryRepository serviceRepository;
  private GitRepositoryResolver resolver;

  @BeforeEach
  void setUp() {
    serviceRepository = mock(IMicroServiceQueryRepository.class);
    resolver = new GitRepositoryResolver(serviceRepository);
  }

  @Test
  void resolveShouldReturnNullForNullEvent() {
    assertNull(resolver.resolve((GitWebhookEvent) null));
    verify(serviceRepository, never()).getServiceByGitUrl(anyString());
  }

  @Test
  void resolveShouldPreferExactGitUrlMatch() {
    MicroserviceBO service = service("svc-1", "https://github.com/owner/repo.git");
    when(serviceRepository.getServiceByGitUrl("https://github.com/owner/repo.git"))
        .thenReturn(service);

    MicroserviceBO result = resolver.resolve("https://github.com/owner/repo.git",
        "https://github.com/other/other.git", "other/other", "other");

    assertSame(service, result);
    verify(serviceRepository, never()).getAllServices();
  }

  @Test
  void resolveShouldUseRepoUrlForExactQueryWhenRepositoryBlank() {
    MicroserviceBO service = service("svc-1", "https://github.com/owner/repo.git");
    when(serviceRepository.getServiceByGitUrl("https://github.com/owner/repo.git"))
        .thenReturn(service);
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repoUrl("https://github.com/owner/repo.git")
        .repoFullName("owner/repo")
        .repoName("repo")
        .build();

    assertSame(service, resolver.resolve(event));
  }

  @Test
  void resolveShouldFallbackWhenExactQueryThrows() {
    MicroserviceBO service = service("svc-1", "https://github.com/owner/repo.git");
    when(serviceRepository.getServiceByGitUrl("https://github.com/owner/repo.git"))
        .thenThrow(new RuntimeException("db down"));
    when(serviceRepository.getAllServices()).thenReturn(Collections.singletonList(service));
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repository("https://github.com/owner/repo.git")
        .repoUrl("https://github.com/owner/repo.git")
        .build();

    assertSame(service, resolver.resolve(event));
  }

  @Test
  void resolveShouldMatchByNormalizedUrlAcrossProtocols() {
    MicroserviceBO service = service("svc-1", "https://github.com/Owner/Repo.git");
    when(serviceRepository.getAllServices()).thenReturn(Collections.singletonList(service));
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repoUrl("git@github.com:owner/repo.git")
        .build();

    assertSame(service, resolver.resolve(event));
  }

  @Test
  void resolveShouldUseRepositoryFieldForNormalizedMatch() {
    MicroserviceBO service = service("svc-1", "git@github.com:owner/repo.git");
    when(serviceRepository.getAllServices()).thenReturn(Collections.singletonList(service));
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repository("https://github.com/Owner/Repo.git")
        .build();

    assertSame(service, resolver.resolve(event));
  }

  @Test
  void resolveShouldMatchByRepoFullName() {
    MicroserviceBO service = service("svc-1", "git@gitlab.com:group/sub/repo.git");
    when(serviceRepository.getAllServices()).thenReturn(Collections.singletonList(service));
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repoFullName("Group/Sub/Repo")
        .build();

    assertSame(service, resolver.resolve(event));
  }

  @Test
  void resolveShouldPreferFullNameMatchOverEarlierNameMatch() {
    MicroserviceBO nameOnly = service("svc-name", "https://github.com/other/repo.git");
    MicroserviceBO fullName = service("svc-full", "https://github.com/owner/repo.git");
    when(serviceRepository.getAllServices()).thenReturn(Arrays.asList(nameOnly, fullName));
    GitWebhookEvent event = GitWebhookEvent.builder()
        .repoFullName("owner/repo")
        .repoName("repo")
        .build();

    assertSame(fullName, resolver.resolve(event));
  }

  @Test
  void resolveShouldFallbackToCaseInsensitiveRepoNameAndSkipBlankGitUrl() {
    MicroserviceBO blank = service("svc-blank", "  ");
    MicroserviceBO first = service("svc-1", "https://github.com/other/MyRepo.git");
    MicroserviceBO second = service("svc-2", "https://github.com/another/myrepo.git");
    when(serviceRepository.getAllServices()).thenReturn(Arrays.asList(blank, first, second));
    GitWebhookEvent event = GitWebhookEvent.builder().repoName("myrepo").build();

    assertSame(first, resolver.resolve(event));
  }

  @Test
  void resolveShouldReturnNullWhenNoServicesOrNoMatch() {
    GitWebhookEvent event = GitWebhookEvent.builder().repoFullName("owner/repo").build();

    when(serviceRepository.getAllServices()).thenReturn(null);
    assertNull(resolver.resolve(event));

    when(serviceRepository.getAllServices()).thenReturn(Collections.emptyList());
    assertNull(resolver.resolve(event));

    MicroserviceBO other = service("svc-1", "https://github.com/other/other.git");
    when(serviceRepository.getAllServices()).thenReturn(Collections.singletonList(other));
    assertNull(resolver.resolve(event));
  }

  private MicroserviceBO service(String serviceId, String gitUrl) {
    MicroserviceBO service = new MicroserviceBO();
    service.setServiceId(serviceId);
    service.setGitUrl(gitUrl);
    return service;
  }
}
