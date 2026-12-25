package com.zj.service.service;

import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.enums.FallbackMode;
import com.zj.domain.repository.service.IEnvironmentAppCommandRepository;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 项目环境兜底同步：把基线环境的实例/服务映射进项目环境的兜底视图。
 *
 * <ul>
 *   <li>REGISTRY_NAMESPACE：Nacos/Zookeeper 视图命名空间镜像基线实例，项目本地部署同名服务时移除镜像</li>
 *   <li>K8S_SERVICE：在项目命名空间创建指向基线服务的同名 ExternalName Service</li>
 * </ul>
 */
@Slf4j
@Service
public class EnvironmentFallbackService {

  private static final Integer APP_DEPLOY_SUCCESS = 2;

  private static final String MIRROR_PREFIX = "mirror-";

  private static final int MAX_MESSAGE_LENGTH = 500;

  private final IEnvironmentQueryRepository environmentRepository;

  private final IEnvironmentAppCommandRepository appRepository;

  private final EnvironmentRegistryManager registryManager;

  private final EnvironmentK8sClient k8sClient;

  public EnvironmentFallbackService(IEnvironmentQueryRepository environmentRepository,
      IEnvironmentAppCommandRepository appRepository, EnvironmentRegistryManager registryManager,
      EnvironmentK8sClient k8sClient) {
    this.environmentRepository = environmentRepository;
    this.appRepository = appRepository;
    this.registryManager = registryManager;
    this.k8sClient = k8sClient;
  }

  /**
   * 同步单个项目环境的兜底视图
   */
  public boolean syncProjectEnv(DeployEnvironmentBO project) {
    if (Objects.isNull(project)
        || !Objects.equals(project.getEnvCategory(), EnvCategory.PROJECT.getType())
        || Objects.equals(project.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      return true;
    }
    if (StringUtils.isBlank(project.getBaselineEnvId())) {
      return false;
    }
    DeployEnvironmentBO baseline = environmentRepository.getEnvironment(project.getBaselineEnvId());
    if (Objects.isNull(baseline)) {
      log.warn("environment baseline missing env={} baseline={}", project.getEnvId(),
          project.getBaselineEnvId());
      return false;
    }
    Integer mode = Objects.isNull(project.getFallbackMode())
        ? FallbackMode.NONE.getType() : project.getFallbackMode();
    if (Objects.equals(mode, FallbackMode.NONE.getType())) {
      return true;
    }
    try {
      if (Objects.equals(mode, FallbackMode.REGISTRY_NAMESPACE.getType())) {
        return syncRegistryMode(project, baseline);
      }
      if (Objects.equals(mode, FallbackMode.K8S_SERVICE.getType())) {
        if (!Objects.equals(project.getEnvType(), EnvType.K8S.getType())) {
          return false;
        }
        return syncK8sServiceMode(project, baseline);
      }
      return true;
    } catch (Exception e) {
      log.error("sync environment fallback failed env={} message={}", project.getEnvId(),
          e.getMessage());
      return false;
    }
  }

  /**
   * 基线环境部署成功后，级联刷新所有引用它的项目环境
   */
  public void syncByBaseline(String baselineEnvId) {
    if (StringUtils.isBlank(baselineEnvId)) {
      return;
    }
    for (DeployEnvironmentBO project : environmentRepository.getProjectsByBaseline(baselineEnvId)) {
      try {
        syncProjectEnv(project);
      } catch (Exception e) {
        log.warn("sync project fallback failed env={} message={}", project.getEnvId(),
            e.getMessage());
      }
    }
  }

  /**
   * 按项目环境当前兜底模式清理视图
   */
  public void cleanupProjectView(DeployEnvironmentBO project, DeployEnvironmentBO baseline) {
    if (Objects.isNull(project)) {
      return;
    }
    Integer mode = Objects.isNull(project.getFallbackMode())
        ? FallbackMode.NONE.getType() : project.getFallbackMode();
    cleanupProjectView(project, baseline, mode);
  }

  /**
   * 按指定兜底模式清理视图（用于兜底模式切换前清理旧模式产物）
   */
  public void cleanupProjectView(DeployEnvironmentBO project, DeployEnvironmentBO baseline,
      Integer mode) {
    if (Objects.isNull(project) || Objects.isNull(mode)) {
      return;
    }
    try {
      if (Objects.equals(mode, FallbackMode.REGISTRY_NAMESPACE.getType())) {
        List<RegistryConfig> registries = baseline != null ? baseline.getRegistryConfigs() : null;
        if (Objects.isNull(registries) || registries.isEmpty()) {
          registries = project.getRegistryConfigs();
        }
        if (Objects.nonNull(registries)) {
          for (RegistryConfig registry : registries) {
            registryManager.deleteViewNamespace(registry, project.getEnvCode());
          }
        }
      } else if (Objects.equals(mode, FallbackMode.K8S_SERVICE.getType())
          && project.getAccessParams() instanceof K8SAccessParams) {
        K8SAccessParams params = (K8SAccessParams) project.getAccessParams();
        for (EnvironmentAppBO app : appRepository.getAppsByEnvId(project.getEnvId())) {
          String serviceName = normalizeK8sServiceName(
              StringUtils.isNotBlank(app.getServiceName()) ? app.getServiceName()
                  : app.getServiceId());
          if (StringUtils.isNotBlank(serviceName)) {
            k8sClient.deleteService(params, project.getEnvCode(), serviceName);
          }
        }
      }
    } catch (Exception e) {
      log.warn("cleanup project fallback view failed env={} message={}", project.getEnvId(),
          e.getMessage());
    }
  }

  /**
   * 注册中心命名空间镜像
   */
  private boolean syncRegistryMode(DeployEnvironmentBO project, DeployEnvironmentBO baseline) {
    List<RegistryConfig> registries = baseline.getRegistryConfigs();
    if (Objects.isNull(registries) || registries.isEmpty()) {
      updateAppsMessage(project.getEnvId(), "关联统一环境未配置注册中心");
      return false;
    }
    boolean allSuccess = true;
    Map<String, EnvironmentAppBO> projectApps = new LinkedHashMap<>();
    for (EnvironmentAppBO app : appRepository.getAppsByEnvId(project.getEnvId())) {
      projectApps.put(app.getServiceId(), app);
    }
    Map<String, EnvironmentAppBO> baselineApps = new LinkedHashMap<>();
    for (EnvironmentAppBO app : appRepository.getAppsByEnvId(baseline.getEnvId())) {
      baselineApps.put(app.getServiceId(), app);
    }
    Map<String, String> candidates = new LinkedHashMap<>();
    for (EnvironmentAppBO app : baselineApps.values()) {
      if (!Objects.equals(app.getDeployStatus(), APP_DEPLOY_SUCCESS)
          || StringUtils.isBlank(app.getServiceId())) {
        continue;
      }
      String serviceName = StringUtils.isNotBlank(app.getServiceName())
          ? app.getServiceName() : app.getServiceId();
      candidates.put(app.getServiceId(), serviceName);
    }
    for (EnvironmentAppBO app : projectApps.values()) {
      if (StringUtils.isNotBlank(app.getServiceId()) && StringUtils.isNotBlank(app.getServiceName())
          && !containsServiceName(candidates.values(), app.getServiceName())) {
        candidates.putIfAbsent(app.getServiceId(), app.getServiceName());
      }
    }
    Set<String> knownNames = new LinkedHashSet<>(candidates.values());
    for (RegistryConfig registry : registries) {
      for (String serviceName : registryManager.listServices(registry, null)) {
        if (StringUtils.isBlank(serviceName) || knownNames.contains(serviceName)) {
          continue;
        }
        candidates.putIfAbsent(serviceName, serviceName);
        knownNames.add(serviceName);
      }
    }
    for (Map.Entry<String, String> entry : candidates.entrySet()) {
      String serviceId = entry.getKey();
      String serviceName = entry.getValue();
      EnvironmentAppBO app = projectApps.get(serviceId);
      if (Objects.isNull(app)) {
        app = findByServiceName(projectApps.values(), serviceName);
      }
      if (Objects.isNull(app)) {
        app = new EnvironmentAppBO();
        app.setEnvId(project.getEnvId());
        app.setServiceId(serviceId);
        app.setServiceName(serviceName);
        app.setDeployStatus(0);
        app.setLocalInstanceCount(0);
        app.setFallbackInstanceCount(0);
      }
      boolean localDeployed = Objects.equals(app.getDeployStatus(), APP_DEPLOY_SUCCESS);
      int maxLocal = 0;
      int maxFallback = 0;
      Set<String> messages = new LinkedHashSet<>();
      for (RegistryConfig registry : registries) {
        List<RegistryInstance> baselineInstances = registryManager.listInstances(registry, null,
            serviceName);
        List<RegistryInstance> viewInstances = registryManager.listInstances(registry,
            project.getEnvCode(), serviceName);
        if (localDeployed) {
          for (RegistryInstance view : viewInstances) {
            if (registryManager.isMirror(view)) {
              registryManager.deregister(registry, project.getEnvCode(), serviceName, view);
            }
          }
          int localCount = 0;
          for (RegistryInstance view : viewInstances) {
            if (!registryManager.isMirror(view)) {
              localCount++;
            }
          }
          maxLocal = Math.max(maxLocal, localCount);
          messages.add("已切换为本地实例，回退实例已移除");
          continue;
        }
        Set<String> baselineKeys = new LinkedHashSet<>();
        for (RegistryInstance base : baselineInstances) {
          baselineKeys.add(registryManager.instanceKey(registry.getType(), base));
        }
        Set<String> existingMirrorKeys = new LinkedHashSet<>();
        for (RegistryInstance view : viewInstances) {
          if (!registryManager.isMirror(view)) {
            continue;
          }
          String key = registryManager.instanceKey(registry.getType(), view);
          String normalizedKey = stripMirrorPrefix(key);
          if (!baselineKeys.contains(key) && !baselineKeys.contains(normalizedKey)) {
            registryManager.deregister(registry, project.getEnvCode(), serviceName, view);
          } else {
            existingMirrorKeys.add(normalizedKey);
          }
        }
        for (RegistryInstance base : baselineInstances) {
          String key = registryManager.instanceKey(registry.getType(), base);
          if (!existingMirrorKeys.contains(key)) {
            boolean registered = registryManager.registerMirror(registry, project.getEnvCode(),
                serviceName, base);
            if (!registered) {
              allSuccess = false;
            }
          }
        }
        int localCount = 0;
        for (RegistryInstance view : viewInstances) {
          if (!registryManager.isMirror(view)) {
            localCount++;
          }
        }
        maxLocal = Math.max(maxLocal, localCount);
        maxFallback = Math.max(maxFallback, baselineInstances.size());
        messages.add(baselineInstances.isEmpty() ? "统一环境暂无可用实例"
            : "已镜像 " + baselineInstances.size() + " 个统一环境实例");
      }
      app.setLocalInstanceCount(maxLocal);
      app.setFallbackInstanceCount(maxFallback);
      app.setMessage(EnvironmentTimeSupport.truncate(String.join("；", messages),
          MAX_MESSAGE_LENGTH));
      appRepository.saveApp(app);
    }
    for (EnvironmentAppBO app : projectApps.values()) {
      if (candidates.containsKey(app.getServiceId())
          || containsServiceName(candidates.values(), app.getServiceName())) {
        continue;
      }
      boolean localDeployed = Objects.equals(app.getDeployStatus(), APP_DEPLOY_SUCCESS);
      for (RegistryConfig registry : registries) {
        for (RegistryInstance view : registryManager.listInstances(registry,
            project.getEnvCode(), app.getServiceName())) {
          if (registryManager.isMirror(view)) {
            registryManager.deregister(registry, project.getEnvCode(), app.getServiceName(), view);
          }
        }
      }
      if (localDeployed) {
        int localCount = 0;
        for (RegistryConfig registry : registries) {
          for (RegistryInstance view : registryManager.listInstances(registry,
              project.getEnvCode(), app.getServiceName())) {
            if (!registryManager.isMirror(view)) {
              localCount++;
              break;
            }
          }
        }
        app.setLocalInstanceCount(Math.max(localCount, app.getLocalInstanceCount() == null
            ? 0 : app.getLocalInstanceCount()));
        app.setFallbackInstanceCount(0);
        app.setMessage("使用本地实例");
      } else {
        app.setLocalInstanceCount(0);
        app.setFallbackInstanceCount(0);
        app.setMessage("统一环境已下线");
      }
      appRepository.saveApp(app);
    }
    return allSuccess;
  }

  /**
   * K8S ExternalName Service 兜底
   */
  private boolean syncK8sServiceMode(DeployEnvironmentBO project, DeployEnvironmentBO baseline) {
    if (!(project.getAccessParams() instanceof K8SAccessParams)) {
      log.warn("k8s access params missing env={}", project.getEnvId());
      return false;
    }
    K8SAccessParams projectParams = (K8SAccessParams) project.getAccessParams();
    String projectNamespace = project.getEnvCode();
    String baselineNamespace = baseline.getAccessParams() instanceof K8SAccessParams
        ? ((K8SAccessParams) baseline.getAccessParams()).getNamespace() : null;
    if (StringUtils.isBlank(baselineNamespace)) {
      baselineNamespace = baseline.getEnvCode();
    }
    boolean allSuccess = true;
    Map<String, EnvironmentAppBO> projectApps = new LinkedHashMap<>();
    for (EnvironmentAppBO app : appRepository.getAppsByEnvId(project.getEnvId())) {
      projectApps.put(app.getServiceId(), app);
    }
    Set<String> baselineServiceNames = new LinkedHashSet<>();
    for (EnvironmentAppBO baselineApp : appRepository.getAppsByEnvId(baseline.getEnvId())) {
      if (!Objects.equals(baselineApp.getDeployStatus(), APP_DEPLOY_SUCCESS)
          || StringUtils.isBlank(baselineApp.getServiceId())) {
        continue;
      }
      String serviceName = normalizeK8sServiceName(
          StringUtils.isNotBlank(baselineApp.getServiceName()) ? baselineApp.getServiceName()
              : baselineApp.getServiceId());
      if (StringUtils.isBlank(serviceName)) {
        continue;
      }
      baselineServiceNames.add(serviceName);
      EnvironmentAppBO app = projectApps.get(baselineApp.getServiceId());
      if (Objects.isNull(app)) {
        app = findByServiceName(projectApps.values(), baselineApp.getServiceName());
      }
      if (Objects.isNull(app)) {
        app = new EnvironmentAppBO();
        app.setEnvId(project.getEnvId());
        app.setServiceId(baselineApp.getServiceId());
        app.setServiceName(StringUtils.isNotBlank(baselineApp.getServiceName())
            ? baselineApp.getServiceName() : baselineApp.getServiceId());
        app.setDeployStatus(0);
        app.setLocalInstanceCount(0);
        app.setFallbackInstanceCount(0);
      }
      boolean localDeployed = Objects.equals(app.getDeployStatus(), APP_DEPLOY_SUCCESS);
      if (localDeployed) {
        k8sClient.deleteService(projectParams, projectNamespace, serviceName);
        app.setLocalInstanceCount(1);
        app.setFallbackInstanceCount(0);
        app.setMessage("已使用本地实例，移除 ExternalName 路由服务");
      } else {
        String externalName = serviceName + "." + baselineNamespace + ".svc.cluster.local";
        String error = k8sClient.applyExternalNameService(projectParams, projectNamespace,
            serviceName, externalName);
        if (StringUtils.isBlank(error)) {
          app.setLocalInstanceCount(0);
          app.setFallbackInstanceCount(1);
          app.setMessage(EnvironmentTimeSupport.truncate(
              "已指向统一环境服务 " + serviceName + "." + baselineNamespace, MAX_MESSAGE_LENGTH));
        } else {
          app.setLocalInstanceCount(0);
          app.setFallbackInstanceCount(0);
          app.setMessage(EnvironmentTimeSupport.truncate(
              "创建 ExternalName 服务失败：" + error, MAX_MESSAGE_LENGTH));
          allSuccess = false;
        }
      }
      appRepository.saveApp(app);
    }
    for (EnvironmentAppBO app : projectApps.values()) {
      String serviceName = normalizeK8sServiceName(
          StringUtils.isNotBlank(app.getServiceName()) ? app.getServiceName() : app.getServiceId());
      if (StringUtils.isBlank(serviceName) || baselineServiceNames.contains(serviceName)) {
        continue;
      }
      boolean localDeployed = Objects.equals(app.getDeployStatus(), APP_DEPLOY_SUCCESS);
      if (localDeployed) {
        k8sClient.deleteService(projectParams, projectNamespace, serviceName);
        app.setMessage("使用本地实例");
      } else {
        k8sClient.deleteService(projectParams, projectNamespace, serviceName);
        app.setMessage("统一环境已下线");
      }
      app.setLocalInstanceCount(localDeployed ? 1 : 0);
      app.setFallbackInstanceCount(0);
      appRepository.saveApp(app);
    }
    return allSuccess;
  }

  private void updateAppsMessage(String envId, String message) {
    for (EnvironmentAppBO app : appRepository.getAppsByEnvId(envId)) {
      app.setLocalInstanceCount(app.getLocalInstanceCount() == null ? 0
          : app.getLocalInstanceCount());
      app.setFallbackInstanceCount(0);
      app.setMessage(EnvironmentTimeSupport.truncate(message, MAX_MESSAGE_LENGTH));
      appRepository.saveApp(app);
    }
  }

  private EnvironmentAppBO findByServiceName(Iterable<EnvironmentAppBO> apps, String serviceName) {
    if (StringUtils.isBlank(serviceName)) {
      return null;
    }
    for (EnvironmentAppBO app : apps) {
      if (Objects.equals(app.getServiceName(), serviceName)) {
        return app;
      }
    }
    return null;
  }

  private boolean containsServiceName(Iterable<String> names, String serviceName) {
    if (StringUtils.isBlank(serviceName)) {
      return false;
    }
    for (String name : names) {
      if (Objects.equals(name, serviceName)) {
        return true;
      }
    }
    return false;
  }

  private String stripMirrorPrefix(String key) {
    if (key != null && key.startsWith(MIRROR_PREFIX)) {
      return key.substring(MIRROR_PREFIX.length());
    }
    return key;
  }

  /**
   * 对齐 K8S 部署器的服务名规则：小写化并把非法字符替换为中划线
   */
  public String normalizeK8sServiceName(String serviceName) {
    if (StringUtils.isBlank(serviceName)) {
      return "";
    }
    String normalized = serviceName.trim().toLowerCase(Locale.ROOT)
        .replaceAll("[^a-z0-9-]", "-");
    normalized = normalized.replaceAll("^-+", "").replaceAll("-+$", "");
    if (normalized.length() > 63) {
      normalized = normalized.substring(0, 63);
      normalized = normalized.replaceAll("-+$", "");
    }
    return normalized;
  }
}
