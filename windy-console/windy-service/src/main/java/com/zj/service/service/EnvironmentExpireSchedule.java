package com.zj.service.service;

import com.zj.contract.rpc.IMasterCommand;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.repository.service.IEnvironmentCommandRepository;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 项目环境到期自动归档：每 5 分钟扫描一次，归档后回收资源并释放运行态端口，部署记录保留。
 */
@Slf4j
@Component
public class EnvironmentExpireSchedule {

  private final IEnvironmentQueryRepository environmentRepository;

  private final IEnvironmentCommandRepository environmentCommandRepository;

  private final EnvironmentProvisionService provisionService;

  private final EnvironmentFallbackService fallbackService;

  private final IMasterCommand masterCommand;

  public EnvironmentExpireSchedule(IEnvironmentQueryRepository environmentRepository,
      IEnvironmentCommandRepository environmentCommandRepository,
      EnvironmentProvisionService provisionService, EnvironmentFallbackService fallbackService,
      IMasterCommand masterCommand) {
    this.environmentRepository = environmentRepository;
    this.environmentCommandRepository = environmentCommandRepository;
    this.provisionService = provisionService;
    this.fallbackService = fallbackService;
    this.masterCommand = masterCommand;
  }

  @Scheduled(cron = "0 */5 * * * ?")
  public void archiveExpired() {
    long now = System.currentTimeMillis();
    List<DeployEnvironmentBO> expiredProjects = environmentRepository.getExpiredProjects(now);
    if (Objects.isNull(expiredProjects) || expiredProjects.isEmpty()) {
      return;
    }
    for (DeployEnvironmentBO project : expiredProjects) {
      try {
        archiveProject(project);
      } catch (Exception e) {
        log.error("archive expired environment failed env={} message={}", project.getEnvId(),
            e.getMessage());
      }
    }
  }

  private void archiveProject(DeployEnvironmentBO project) {
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(project.getEnvId());
    update.setEnvStatus(EnvStatus.ARCHIVED.getType());
    environmentCommandRepository.updateEnvironment(update);
    log.info("environment expired and archived env={} code={}", project.getEnvId(),
        project.getEnvCode());
    DeployEnvironmentBO baseline = StringUtils.isBlank(project.getBaselineEnvId()) ? null
        : environmentRepository.getEnvironment(project.getBaselineEnvId());
    try {
      provisionService.cleanup(project, baseline);
    } catch (Exception e) {
      log.warn("cleanup expired environment resource failed env={} message={}", project.getEnvId(),
          e.getMessage());
    }
    try {
      fallbackService.cleanupProjectView(project, baseline);
    } catch (Exception e) {
      log.warn("cleanup expired environment fallback view failed env={} message={}",
          project.getEnvId(), e.getMessage());
    }
    try {
      masterCommand.releaseEnvironmentPorts(project.getEnvId());
    } catch (Exception e) {
      log.warn("release expired environment ports failed env={} message={}", project.getEnvId(),
          e.getMessage());
    }
  }
}
