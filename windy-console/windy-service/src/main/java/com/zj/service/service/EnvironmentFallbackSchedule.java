package com.zj.service.service;

import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.FallbackMode;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 兜底视图定时对齐：每 10 分钟把未归档项目环境的兜底视图与基线重新对齐。
 */
@Slf4j
@Component
public class EnvironmentFallbackSchedule {

  private final IEnvironmentQueryRepository environmentRepository;

  private final EnvironmentFallbackService fallbackService;

  public EnvironmentFallbackSchedule(IEnvironmentQueryRepository environmentRepository,
      EnvironmentFallbackService fallbackService) {
    this.environmentRepository = environmentRepository;
    this.fallbackService = fallbackService;
  }

  @Scheduled(cron = "0 */10 * * * ?")
  public void syncFallback() {
    List<DeployEnvironmentBO> projects = environmentRepository.getAllUnArchivedProjects();
    if (Objects.isNull(projects) || projects.isEmpty()) {
      return;
    }
    for (DeployEnvironmentBO project : projects) {
      Integer status = project.getEnvStatus();
      if (!Objects.equals(status, EnvStatus.ACTIVE.getType())
          && !Objects.equals(status, EnvStatus.DISABLED.getType())) {
        continue;
      }
      Integer mode = Objects.isNull(project.getFallbackMode())
          ? FallbackMode.NONE.getType() : project.getFallbackMode();
      if (Objects.equals(mode, FallbackMode.NONE.getType())) {
        continue;
      }
      try {
        fallbackService.syncProjectEnv(project);
      } catch (Exception e) {
        log.warn("scheduled sync fallback failed env={} message={}", project.getEnvId(),
            e.getMessage());
      }
    }
  }
}
