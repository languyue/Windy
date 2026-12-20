package com.zj.service.service;

import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.enums.FallbackMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 项目环境资源准备与回收：K8s namespace、SSH 独立目录、注册中心兜底视图（以及 ExternalName 服务）。
 */
@Slf4j
@Component
public class EnvironmentProvisionService {

  private final EnvironmentK8sClient k8sClient;

  private final EnvironmentSshExecutor sshExecutor;

  private final EnvironmentRegistryManager registryManager;

  public EnvironmentProvisionService(EnvironmentK8sClient k8sClient,
      EnvironmentSshExecutor sshExecutor, EnvironmentRegistryManager registryManager) {
    this.k8sClient = k8sClient;
    this.sshExecutor = sshExecutor;
    this.registryManager = registryManager;
  }

  /**
   * 准备项目环境资源
   */
  public ProvisionResult provision(DeployEnvironmentBO env, DeployEnvironmentBO baseline) {
    if (Objects.isNull(env)) {
      return ProvisionResult.fail("环境信息为空");
    }
    List<String> messages = new ArrayList<>();
    if (Objects.equals(env.getEnvType(), EnvType.K8S.getType())) {
      if (!(env.getAccessParams() instanceof K8SAccessParams)) {
        return ProvisionResult.fail("K8S 连接参数不完整");
      }
      K8SAccessParams params = (K8SAccessParams) env.getAccessParams();
      String error = k8sClient.createNamespace(params, env.getEnvCode());
      if (StringUtils.isNotBlank(error)) {
        return ProvisionResult.fail("创建 K8s namespace 失败：" + error);
      }
      messages.add("K8s namespace " + env.getEnvCode() + " 已就绪");
    } else if (Objects.equals(env.getEnvType(), EnvType.SSH.getType())) {
      if (!(env.getAccessParams() instanceof SSHParams)) {
        return ProvisionResult.fail("SSH 连接参数不完整");
      }
      SSHParams params = (SSHParams) env.getAccessParams();
      String remotePath = params.getRemotePath();
      if (StringUtils.isBlank(remotePath)) {
        remotePath = EnvironmentParamSupport.projectRemotePath(baselineRemotePath(baseline),
            env.getEnvCode());
      }
      String error = sshExecutor.makeDirectory(params, remotePath);
      if (StringUtils.isNotBlank(error)) {
        return ProvisionResult.fail("创建 SSH 目录失败：" + error);
      }
      messages.add("SSH 目录 " + remotePath + " 已就绪");
    } else {
      return ProvisionResult.fail("不支持的环境类型");
    }
    if (Objects.equals(env.getFallbackMode(), FallbackMode.REGISTRY_NAMESPACE.getType())) {
      List<RegistryConfig> registries = baseline == null ? null : baseline.getRegistryConfigs();
      if (Objects.isNull(registries) || registries.isEmpty()) {
        registries = env.getRegistryConfigs();
      }
      if (Objects.isNull(registries) || registries.isEmpty()) {
        return ProvisionResult.fail("关联统一环境未配置注册中心");
      }
      for (RegistryConfig registry : registries) {
        if (!registryManager.ensureViewNamespace(registry, env.getEnvCode())) {
          return ProvisionResult.fail("创建注册中心路由视图失败："
              + StringUtils.defaultString(registry.getType()) + " "
              + StringUtils.defaultString(registry.getServerAddr()));
        }
        messages.add("注册中心路由视图已就绪：" + StringUtils.defaultString(registry.getType()));
      }
    }
    return ProvisionResult.success(String.join("；", messages));
  }

  /**
   * 回收项目环境资源（尽力而为）：删除 K8s 命名空间/SSH 目录与进程/注册中心视图
   */
  public void cleanup(DeployEnvironmentBO env, DeployEnvironmentBO baseline) {
    if (Objects.isNull(env)) {
      return;
    }
    try {
      if (Objects.equals(env.getEnvType(), EnvType.K8S.getType())
          && env.getAccessParams() instanceof K8SAccessParams) {
        k8sClient.deleteNamespace((K8SAccessParams) env.getAccessParams(), env.getEnvCode());
      } else if (Objects.equals(env.getEnvType(), EnvType.SSH.getType())
          && env.getAccessParams() instanceof SSHParams) {
        SSHParams params = (SSHParams) env.getAccessParams();
        sshExecutor.removeDirectoryAndStopProcess(params, params.getRemotePath());
      }
    } catch (Exception e) {
      log.warn("cleanup environment resource failed env={} message={}", env.getEnvId(),
          e.getMessage());
    }
    if (Objects.equals(env.getFallbackMode(), FallbackMode.REGISTRY_NAMESPACE.getType())) {
      List<RegistryConfig> registries = baseline == null ? null : baseline.getRegistryConfigs();
      if (Objects.isNull(registries) || registries.isEmpty()) {
        registries = env.getRegistryConfigs();
      }
      if (Objects.nonNull(registries)) {
        for (RegistryConfig registry : registries) {
          try {
            registryManager.deleteViewNamespace(registry, env.getEnvCode());
          } catch (Exception e) {
            log.warn("cleanup registry view failed env={} message={}", env.getEnvCode(),
                e.getMessage());
          }
        }
      }
    }
  }

  private String baselineRemotePath(DeployEnvironmentBO baseline) {
    if (Objects.isNull(baseline) || !(baseline.getAccessParams() instanceof SSHParams)) {
      return null;
    }
    return ((SSHParams) baseline.getAccessParams()).getRemotePath();
  }

  @Data
  public static class ProvisionResult {

    private boolean success;

    private String message;

    public static ProvisionResult success(String message) {
      ProvisionResult result = new ProvisionResult();
      result.setSuccess(true);
      result.setMessage(message);
      return result;
    }

    public static ProvisionResult fail(String message) {
      ProvisionResult result = new ProvisionResult();
      result.setSuccess(false);
      result.setMessage(message);
      return result;
    }
  }
}
