package com.zj.service.service;

import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.domain.entity.enums.RegistryType;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

@Component
public class EnvironmentRegistryManager {

  private final Map<String, EnvironmentRegistryClient> clients = new ConcurrentHashMap<>();

  public EnvironmentRegistryManager(List<EnvironmentRegistryClient> clientList) {
    if (Objects.nonNull(clientList)) {
      clientList.forEach(client -> clients.put(client.type().toUpperCase(Locale.ROOT), client));
    }
  }

  public EnvironmentRegistryClient client(String type) {
    if (StringUtils.isBlank(type)) {
      return null;
    }
    return clients.get(type.trim().toUpperCase(Locale.ROOT));
  }

  public boolean isSupported(String type) {
    return Objects.nonNull(client(type));
  }

  public boolean ping(RegistryConfig config) {
    if (Objects.isNull(config)) {
      return false;
    }
    EnvironmentRegistryClient client = client(config.getType());
    return Objects.nonNull(client) && client.ping(config);
  }

  public boolean ensureViewNamespace(RegistryConfig config, String envCode) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    return Objects.nonNull(client) && client.ensureViewNamespace(config, envCode);
  }

  public void deleteViewNamespace(RegistryConfig config, String envCode) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    if (Objects.nonNull(client)) {
      client.deleteViewNamespace(config, envCode);
    }
  }

  public List<String> listServices(RegistryConfig config, String envCode) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    if (Objects.isNull(client)) {
      return Collections.emptyList();
    }
    return client.listServices(config, envCode);
  }

  public List<RegistryInstance> listInstances(RegistryConfig config, String envCode,
      String serviceName) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    if (Objects.isNull(client)) {
      return Collections.emptyList();
    }
    return client.listInstances(config, envCode, serviceName);
  }

  public boolean deregister(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    return Objects.nonNull(client)
        && client.deregisterInstance(config, envCode, serviceName, instance);
  }

  /**
   * 将基线实例镜像进项目环境视图
   */
  public boolean registerMirror(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance baseline) {
    EnvironmentRegistryClient client = client(Objects.isNull(config) ? null : config.getType());
    if (Objects.isNull(client) || Objects.isNull(baseline)) {
      return false;
    }
    RegistryInstance copy = new RegistryInstance();
    copy.setIp(baseline.getIp());
    copy.setPort(baseline.getPort());
    copy.setWeight(baseline.getWeight());
    copy.setHealthy(true);
    copy.setEnabled(true);
    copy.setEphemeral(false);
    copy.setMirror(true);
    Map<String, String> metadata = new LinkedHashMap<>();
    if (Objects.nonNull(baseline.getMetadata())) {
      metadata.putAll(baseline.getMetadata());
    }
    metadata.put("windy-mirror", "true");
    metadata.put("windy-env", envCode);
    copy.setMetadata(metadata);
    String instanceId = baseline.getInstanceId();
    if (StringUtils.isBlank(instanceId)) {
      instanceId = baseline.getIp() + ":" + baseline.getPort();
    }
    if (RegistryType.ZOOKEEPER.getType().equalsIgnoreCase(client.type())
        && !instanceId.startsWith("mirror-")) {
      instanceId = "mirror-" + instanceId;
    }
    copy.setInstanceId(instanceId);
    copy.setData(baseline.getData());
    return client.registerInstance(config, envCode, serviceName, copy);
  }

  /**
   * 实例唯一标识：Nacos 用 ip:port，Zookeeper 用节点名
   */
  public String instanceKey(String type, RegistryInstance instance) {
    if (Objects.isNull(instance)) {
      return "";
    }
    if (RegistryType.ZOOKEEPER.getType().equalsIgnoreCase(type)) {
      return StringUtils.defaultString(instance.getInstanceId());
    }
    return StringUtils.defaultString(instance.getIp()) + ":" + instance.getPort();
  }

  public boolean isMirror(RegistryInstance instance) {
    return Objects.nonNull(instance) && Boolean.TRUE.equals(instance.getMirror());
  }
}
