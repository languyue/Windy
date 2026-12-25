package com.zj.service.service;

import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import com.zj.service.entity.EnvironmentCheckRequest;
import com.zj.service.entity.EnvironmentCheckResult;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 环境连接检测：保存前配置检测与环境健康检测。
 */
@Slf4j
@Service
public class EnvironmentCheckService {

  private final EnvironmentK8sClient k8sClient;

  private final EnvironmentSshExecutor sshExecutor;

  private final EnvironmentRegistryManager registryManager;

  private final IEnvironmentQueryRepository environmentQueryRepository;

  public EnvironmentCheckService(EnvironmentK8sClient k8sClient,
      EnvironmentSshExecutor sshExecutor, EnvironmentRegistryManager registryManager,
      IEnvironmentQueryRepository environmentQueryRepository) {
    this.k8sClient = k8sClient;
    this.sshExecutor = sshExecutor;
    this.registryManager = registryManager;
    this.environmentQueryRepository = environmentQueryRepository;
  }

  /**
   * 统一环境保存前的连接检测：密码/Token 为掩码时沿用已保存的环境配置
   */
  public EnvironmentCheckResult checkConfig(EnvironmentCheckRequest request) {
    if (Objects.isNull(request)) {
      return EnvironmentCheckResult.of(false, "环境连接参数不合法");
    }
    Integer envType = request.getEnvType();
    DeployEnvironmentBO existing = StringUtils.isBlank(request.getEnvId()) ? null
        : environmentQueryRepository.getEnvironment(request.getEnvId());
    Object existingParams = Objects.nonNull(existing)
        && Objects.equals(existing.getEnvType(), envType) ? existing.getAccessParams() : null;
    String message;
    if (Objects.equals(envType, EnvType.K8S.getType())) {
      K8SAccessParams params = EnvironmentParamSupport.toK8SParams(request.getEnvParams(),
          existingParams instanceof K8SAccessParams ? (K8SAccessParams) existingParams : null);
      if (StringUtils.isBlank(params.getApiService()) || StringUtils.isBlank(params.getToken())) {
        return EnvironmentCheckResult.of(false, "请填写 K8S 集群地址与访问 Token");
      }
      EnvironmentCheckResult result = k8sClient.checkCluster(params);
      if (!Boolean.TRUE.equals(result.getHealthy())) {
        return result;
      }
      message = result.getMessage();
    } else if (Objects.equals(envType, EnvType.SSH.getType())) {
      SSHParams params = EnvironmentParamSupport.toSSHParams(request.getEnvParams(),
          existingParams instanceof SSHParams ? (SSHParams) existingParams : null);
      if (StringUtils.isBlank(params.getSshIp()) || StringUtils.isBlank(params.getUser())
          || StringUtils.isBlank(params.getPassword())) {
        return EnvironmentCheckResult.of(false, "请填写 SSH 主机、用户与密码");
      }
      EnvironmentCheckResult result = sshExecutor.checkConnect(params);
      if (!Boolean.TRUE.equals(result.getHealthy())) {
        return result;
      }
      message = result.getMessage();
    } else {
      return EnvironmentCheckResult.of(false, "不支持的环境类型");
    }
    List<RegistryConfig> registries = request.getRegistryList();
    if (Objects.nonNull(registries)) {
      for (RegistryConfig registry : registries) {
        if (Objects.isNull(registry)) {
          continue;
        }
        if (!registryManager.isSupported(registry.getType())) {
          return EnvironmentCheckResult.of(false,
              "不支持的注册中心类型：" + StringUtils.defaultString(registry.getType()));
        }
        if (!registryManager.ping(registry)) {
          return EnvironmentCheckResult.of(false, "注册中心连接失败："
              + StringUtils.defaultString(registry.getType()) + " "
              + StringUtils.defaultString(registry.getServerAddr()));
        }
      }
    }
    return EnvironmentCheckResult.of(true,
        StringUtils.defaultString(message) + "，注册中心连接正常");
  }

  /**
   * 环境健康检测：已归档直接失败；K8S 检测命名空间；SSH 检测连通性与项目环境目录
   */
  public EnvironmentCheckResult checkHealth(DeployEnvironmentBO env) {
    if (Objects.isNull(env)) {
      return EnvironmentCheckResult.of(false, "环境不存在");
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      return EnvironmentCheckResult.of(false, "环境已归档");
    }
    if (Objects.equals(env.getEnvType(), EnvType.K8S.getType())) {
      if (!(env.getAccessParams() instanceof K8SAccessParams)) {
        return EnvironmentCheckResult.of(false, "K8S 连接参数不完整");
      }
      K8SAccessParams params = (K8SAccessParams) env.getAccessParams();
      String namespace = StringUtils.isNotBlank(params.getNamespace())
          ? params.getNamespace() : env.getEnvCode();
      return k8sClient.checkNamespace(params, namespace);
    }
    if (Objects.equals(env.getEnvType(), EnvType.SSH.getType())) {
      if (!(env.getAccessParams() instanceof SSHParams)) {
        return EnvironmentCheckResult.of(false, "SSH 连接参数不完整");
      }
      SSHParams params = (SSHParams) env.getAccessParams();
      EnvironmentCheckResult connect = sshExecutor.checkConnect(params);
      if (!Boolean.TRUE.equals(connect.getHealthy())) {
        return connect;
      }
      if (Objects.equals(env.getEnvCategory(), EnvCategory.PROJECT.getType())
          && StringUtils.isNotBlank(params.getRemotePath())) {
        return sshExecutor.checkDirectory(params, params.getRemotePath());
      }
      return connect;
    }
    return EnvironmentCheckResult.of(false, "不支持的环境类型");
  }
}
