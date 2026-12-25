package com.zj.service.service;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.event.EnvironmentDeployEvent;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import com.zj.domain.entity.bo.service.EnvironmentDeployRecordBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.repository.service.IEnvironmentAppCommandRepository;
import com.zj.domain.repository.service.IEnvironmentDeployRecordCommandRepository;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 环境部署回调：master 在节点部署结束后回报结果，console 落部署记录、更新已部署应用并触发兜底同步。
 */
@Slf4j
@Service
public class EnvironmentDeployCallbackService {

  private static final int RECORD_STATUS_SUCCESS = 1;

  private static final int RECORD_STATUS_FAIL = 2;

  private static final int APP_STATUS_SUCCESS = 2;

  private static final int APP_STATUS_FAIL = 3;

  private final IEnvironmentQueryRepository environmentRepository;

  private final IEnvironmentAppCommandRepository appRepository;

  private final IEnvironmentDeployRecordCommandRepository recordRepository;

  private final IMicroServiceQueryRepository microServiceQueryRepository;

  private final UniqueIdService uniqueIdService;

  private final EnvironmentFallbackService fallbackService;

  public EnvironmentDeployCallbackService(IEnvironmentQueryRepository environmentRepository,
      IEnvironmentAppCommandRepository appRepository,
      IEnvironmentDeployRecordCommandRepository recordRepository,
      IMicroServiceQueryRepository microServiceQueryRepository, UniqueIdService uniqueIdService,
      EnvironmentFallbackService fallbackService) {
    this.environmentRepository = environmentRepository;
    this.appRepository = appRepository;
    this.recordRepository = recordRepository;
    this.microServiceQueryRepository = microServiceQueryRepository;
    this.uniqueIdService = uniqueIdService;
    this.fallbackService = fallbackService;
  }

  public boolean handle(EnvironmentDeployEvent event) {
    if (Objects.isNull(event) || StringUtils.isBlank(event.getEnvId())
        || StringUtils.isBlank(event.getServiceId())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_DEPLOY_CALLBACK_INVALID);
    }
    DeployEnvironmentBO env = environmentRepository.getEnvironment(event.getEnvId());
    if (Objects.isNull(env)) {
      log.warn("environment deploy callback env not found env={} service={}", event.getEnvId(),
          event.getServiceId());
      return false;
    }
    long now = System.currentTimeMillis();
    long deployTime = Objects.isNull(event.getDeployTime()) ? now : event.getDeployTime();
    boolean success = Boolean.TRUE.equals(event.getSuccess());
    String serviceName = resolveServiceName(event.getServiceId(), event.getServiceName());
    String message = EnvironmentTimeSupport.truncate(event.getMessage(), 500);

    EnvironmentDeployRecordBO record = new EnvironmentDeployRecordBO();
    record.setRecordId(uniqueIdService.getUniqueId());
    record.setEnvId(env.getEnvId());
    record.setServiceId(event.getServiceId());
    record.setServiceName(serviceName);
    record.setVersion(event.getVersion());
    record.setPort(event.getPort());
    record.setStatus(success ? RECORD_STATUS_SUCCESS : RECORD_STATUS_FAIL);
    record.setMessage(message);
    record.setDeployTime(deployTime);
    record.setCreateTime(now);
    recordRepository.saveRecord(record);

    EnvironmentAppBO app = appRepository.getApp(env.getEnvId(), event.getServiceId());
    Integer previousStatus = Objects.isNull(app) ? null : app.getDeployStatus();
    if (Objects.isNull(app)) {
      app = new EnvironmentAppBO();
      app.setEnvId(env.getEnvId());
      app.setServiceId(event.getServiceId());
      app.setDeployStatus(0);
      app.setLocalInstanceCount(0);
      app.setFallbackInstanceCount(0);
    }
    app.setServiceName(serviceName);
    if (StringUtils.isNotBlank(event.getVersion())) {
      app.setVersion(event.getVersion());
    }
    app.setDeployTime(deployTime);
    if (success) {
      app.setDeployStatus(APP_STATUS_SUCCESS);
      app.setLocalInstanceCount(1);
      app.setMessage(StringUtils.isBlank(message) ? "部署成功" : message);
    } else {
      app.setDeployStatus(APP_STATUS_FAIL);
      if (!Objects.equals(previousStatus, APP_STATUS_SUCCESS)) {
        app.setLocalInstanceCount(0);
      }
      app.setMessage(StringUtils.isBlank(message) ? "部署失败" : "部署失败：" + message);
    }
    appRepository.saveApp(app);

    try {
      if (Objects.equals(env.getEnvCategory(), EnvCategory.PROJECT.getType())) {
        fallbackService.syncProjectEnv(env);
      } else if (success) {
        fallbackService.syncByBaseline(env.getEnvId());
      }
    } catch (Exception e) {
      log.warn("sync fallback after deploy callback failed env={} message={}", env.getEnvId(),
          e.getMessage());
    }
    return true;
  }

  private String resolveServiceName(String serviceId, String serviceName) {
    if (StringUtils.isNotBlank(serviceName)) {
      return serviceName;
    }
    try {
      MicroserviceBO microservice = microServiceQueryRepository.queryServiceDetail(serviceId);
      if (Objects.nonNull(microservice) && StringUtils.isNotBlank(microservice.getServiceName())) {
        return microservice.getServiceName();
      }
    } catch (Exception e) {
      log.warn("query microservice failed serviceId={} message={}", serviceId, e.getMessage());
    }
    return serviceId;
  }
}
