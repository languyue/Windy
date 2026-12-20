package com.zj.service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.support.json.ContractJson;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.apache.zookeeper.CreateMode;
import org.apache.zookeeper.KeeperException;
import org.apache.zookeeper.Watcher;
import org.apache.zookeeper.ZooDefs;
import org.apache.zookeeper.ZooKeeper;
import org.apache.zookeeper.data.Stat;
import org.springframework.stereotype.Component;

/**
 * Zookeeper 注册中心客户端：基线根路径取配置的 namespace（默认 /services），
 * 项目环境视图根路径固定为 /windy/{envCode}。
 */
@Slf4j
@Component
public class ZookeeperRegistryClient implements EnvironmentRegistryClient {

  private static final String TYPE = "ZOOKEEPER";

  private static final String VIEW_ROOT = "/windy";

  private static final String DEFAULT_ROOT = "/services";

  private static final String DEFAULT_PORT = "2181";

  private static final String MIRROR_PREFIX = "mirror-";

  private static final int SESSION_TIMEOUT_MILLIS = 8000;

  private static final int CONNECT_TIMEOUT_MILLIS = 5000;

  @Override
  public String type() {
    return TYPE;
  }

  @Override
  public boolean ping(RegistryConfig config) {
    if (Objects.isNull(config)) {
      return false;
    }
    String first = EnvironmentNetworkSupport.firstAddress(config.getServerAddr());
    if (StringUtils.isBlank(first)) {
      return false;
    }
    return EnvironmentNetworkSupport.tcpReachable(first, Integer.parseInt(DEFAULT_PORT));
  }

  @Override
  public boolean ensureViewNamespace(RegistryConfig config, String envCode) {
    if (Objects.isNull(config) || StringUtils.isBlank(envCode)) {
      return false;
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return false;
    }
    try {
      ensurePersistentPath(zooKeeper, VIEW_ROOT);
      ensurePersistentPath(zooKeeper, rootPath(config, envCode));
      return true;
    } catch (Exception e) {
      log.warn("zookeeper create view root failed env={} message={}", envCode, e.getMessage());
      return false;
    } finally {
      close(zooKeeper);
    }
  }

  @Override
  public void deleteViewNamespace(RegistryConfig config, String envCode) {
    if (Objects.isNull(config) || StringUtils.isBlank(envCode)) {
      return;
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return;
    }
    try {
      deleteRecursive(zooKeeper, rootPath(config, envCode));
    } catch (Exception e) {
      log.warn("zookeeper delete view root failed env={} message={}", envCode, e.getMessage());
    } finally {
      close(zooKeeper);
    }
  }

  @Override
  public List<String> listServices(RegistryConfig config, String envCode) {
    List<String> services = new ArrayList<>();
    if (Objects.isNull(config)) {
      return services;
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return services;
    }
    try {
      String root = rootPath(config, envCode);
      if (Objects.isNull(zooKeeper.exists(root, false))) {
        return services;
      }
      List<String> children = zooKeeper.getChildren(root, false);
      for (String child : children) {
        if (StringUtils.isBlank(child) || "zookeeper".equalsIgnoreCase(child)) {
          continue;
        }
        services.add(child);
      }
    } catch (KeeperException.NoNodeException e) {
      return services;
    } catch (Exception e) {
      log.warn("zookeeper list services failed addr={} message={}", config.getServerAddr(),
          e.getMessage());
    } finally {
      close(zooKeeper);
    }
    return services;
  }

  @Override
  public List<RegistryInstance> listInstances(RegistryConfig config, String envCode,
      String serviceName) {
    List<RegistryInstance> instances = new ArrayList<>();
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName)) {
      return instances;
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return instances;
    }
    try {
      String servicePath = joinPath(rootPath(config, envCode), serviceName);
      if (Objects.isNull(zooKeeper.exists(servicePath, false))) {
        return instances;
      }
      List<String> children = zooKeeper.getChildren(servicePath, false);
      for (String child : children) {
        String childPath = joinPath(servicePath, child);
        RegistryInstance instance = new RegistryInstance();
        instance.setInstanceId(child);
        instance.setMirror(child.startsWith(MIRROR_PREFIX));
        instance.setWeight(1.0);
        instance.setHealthy(true);
        instance.setEnabled(true);
        instance.setEphemeral(false);
        try {
          byte[] bytes = zooKeeper.getData(childPath, false, null);
          String data = Objects.isNull(bytes) ? "" : new String(bytes, StandardCharsets.UTF_8);
          instance.setData(data);
          applyData(instance, data);
        } catch (Exception e) {
          log.debug("zookeeper read instance data failed path={} message={}", childPath,
              e.getMessage());
        }
        instances.add(instance);
      }
    } catch (KeeperException.NoNodeException e) {
      return instances;
    } catch (Exception e) {
      log.warn("zookeeper list instances failed service={} message={}", serviceName, e.getMessage());
    } finally {
      close(zooKeeper);
    }
    return instances;
  }

  @Override
  public boolean registerInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance) {
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName) || Objects.isNull(instance)) {
      return false;
    }
    String instanceId = instance.getInstanceId();
    if (StringUtils.isBlank(instanceId)) {
      instanceId = StringUtils.defaultString(instance.getIp()) + ":" + instance.getPort();
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return false;
    }
    try {
      String servicePath = joinPath(rootPath(config, envCode), serviceName);
      ensurePersistentPath(zooKeeper, servicePath);
      String nodePath = joinPath(servicePath, instanceId);
      byte[] data = registerData(instance);
      Stat stat = zooKeeper.exists(nodePath, false);
      if (Objects.nonNull(stat)) {
        zooKeeper.setData(nodePath, data, -1);
      } else {
        zooKeeper.create(nodePath, data, ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
      }
      return true;
    } catch (KeeperException.NodeExistsException e) {
      return true;
    } catch (Exception e) {
      log.warn("zookeeper register instance failed service={} node={} message={}", serviceName,
          instanceId, e.getMessage());
      return false;
    } finally {
      close(zooKeeper);
    }
  }

  @Override
  public boolean deregisterInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance) {
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName) || Objects.isNull(instance)
        || StringUtils.isBlank(instance.getInstanceId())) {
      return false;
    }
    ZooKeeper zooKeeper = connect(config);
    if (Objects.isNull(zooKeeper)) {
      return false;
    }
    try {
      String nodePath = joinPath(joinPath(rootPath(config, envCode), serviceName),
          instance.getInstanceId());
      if (Objects.nonNull(zooKeeper.exists(nodePath, false))) {
        zooKeeper.delete(nodePath, -1);
      }
      return true;
    } catch (KeeperException.NoNodeException e) {
      return true;
    } catch (Exception e) {
      log.warn("zookeeper deregister instance failed service={} node={} message={}", serviceName,
          instance.getInstanceId(), e.getMessage());
      return false;
    } finally {
      close(zooKeeper);
    }
  }

  private ZooKeeper connect(RegistryConfig config) {
    String connectString = connectString(config.getServerAddr());
    if (StringUtils.isBlank(connectString)) {
      return null;
    }
    final CountDownLatch latch = new CountDownLatch(1);
    ZooKeeper zooKeeper = null;
    try {
      zooKeeper = new ZooKeeper(connectString, SESSION_TIMEOUT_MILLIS, event -> {
        Watcher.Event.KeeperState state = event.getState();
        if (state == Watcher.Event.KeeperState.SyncConnected
            || state == Watcher.Event.KeeperState.ConnectedReadOnly) {
          latch.countDown();
        }
      });
      if (StringUtils.isNotBlank(config.getUsername())) {
        String auth = config.getUsername() + ":" + StringUtils.defaultString(config.getPassword());
        zooKeeper.addAuthInfo("digest", auth.getBytes(StandardCharsets.UTF_8));
      }
      if (!latch.await(CONNECT_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)) {
        log.warn("zookeeper connect timeout addr={}", connectString);
        close(zooKeeper);
        return null;
      }
      return zooKeeper;
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      close(zooKeeper);
      return null;
    } catch (Exception e) {
      log.warn("zookeeper connect failed addr={} message={}", connectString, e.getMessage());
      close(zooKeeper);
      return null;
    }
  }

  private void close(ZooKeeper zooKeeper) {
    if (Objects.isNull(zooKeeper)) {
      return;
    }
    try {
      zooKeeper.close();
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception ignore) {
      // 关闭失败忽略
    }
  }

  private String connectString(String serverAddr) {
    if (StringUtils.isBlank(serverAddr)) {
      return "";
    }
    List<String> hosts = new ArrayList<>();
    String[] parts = serverAddr.split(",");
    for (String part : parts) {
      String addr = EnvironmentNetworkSupport.stripScheme(part);
      int slash = addr.indexOf('/');
      if (slash > 0) {
        addr = addr.substring(0, slash);
      }
      if (StringUtils.isBlank(addr)) {
        continue;
      }
      if (!addr.contains(":")) {
        addr = addr + ":" + DEFAULT_PORT;
      }
      hosts.add(addr);
    }
    return String.join(",", hosts);
  }

  private String rootPath(RegistryConfig config, String envCode) {
    if (StringUtils.isNotBlank(envCode)) {
      return VIEW_ROOT + "/" + envCode;
    }
    String namespace = Objects.isNull(config) ? null : config.getNamespace();
    if (StringUtils.isBlank(namespace)) {
      return DEFAULT_ROOT;
    }
    String path = namespace.trim();
    if (!path.startsWith("/")) {
      path = "/" + path;
    }
    while (path.length() > 1 && path.endsWith("/")) {
      path = path.substring(0, path.length() - 1);
    }
    return path;
  }

  private String joinPath(String parent, String child) {
    if (parent.endsWith("/")) {
      return parent + child;
    }
    return parent + "/" + child;
  }

  private void ensurePersistentPath(ZooKeeper zooKeeper, String path)
      throws KeeperException, InterruptedException {
    if (StringUtils.isBlank(path) || "/".equals(path)) {
      return;
    }
    String[] segments = path.split("/");
    StringBuilder current = new StringBuilder();
    for (String segment : segments) {
      if (segment.isEmpty()) {
        continue;
      }
      current.append("/").append(segment);
      String nodePath = current.toString();
      if (Objects.isNull(zooKeeper.exists(nodePath, false))) {
        try {
          zooKeeper.create(nodePath, new byte[0], ZooDefs.Ids.OPEN_ACL_UNSAFE, CreateMode.PERSISTENT);
        } catch (KeeperException.NodeExistsException ignore) {
          // 并发创建时已存在，忽略
        }
      }
    }
  }

  private void deleteRecursive(ZooKeeper zooKeeper, String path)
      throws KeeperException, InterruptedException {
    if (StringUtils.isBlank(path) || "/".equals(path)) {
      return;
    }
    if (Objects.isNull(zooKeeper.exists(path, false))) {
      return;
    }
    List<String> children = zooKeeper.getChildren(path, false);
    for (String child : children) {
      deleteRecursive(zooKeeper, joinPath(path, child));
    }
    try {
      zooKeeper.delete(path, -1);
    } catch (KeeperException.NoNodeException ignore) {
      // 并发删除忽略
    }
  }

  private byte[] registerData(RegistryInstance instance) {
    String data = instance.getData();
    if (StringUtils.isBlank(data)) {
      Map<String, Object> payload = new LinkedHashMap<>();
      payload.put("address", instance.getIp());
      payload.put("port", Objects.isNull(instance.getPort()) ? 0 : instance.getPort());
      payload.put("weight", Objects.isNull(instance.getWeight()) ? 1.0 : instance.getWeight());
      payload.put("metadata", Objects.isNull(instance.getMetadata())
          ? Collections.emptyMap() : instance.getMetadata());
      data = ContractJson.write(payload);
    }
    return StringUtils.defaultString(data).getBytes(StandardCharsets.UTF_8);
  }

  /**
   * 尝试从节点数据中解析 ip/port/metadata，解析失败保持默认值
   */
  private void applyData(RegistryInstance instance, String data) {
    if (StringUtils.isBlank(data) || !data.trim().startsWith("{")) {
      return;
    }
    try {
      JsonNode node = ContractJson.readTree(data);
      if (Objects.isNull(node)) {
        return;
      }
      String ip = text(node, "address");
      if (StringUtils.isBlank(ip)) {
        ip = text(node, "ip");
      }
      if (StringUtils.isBlank(ip)) {
        ip = text(node, "host");
      }
      if (StringUtils.isNotBlank(ip)) {
        instance.setIp(ip);
      }
      JsonNode portNode = node.get("port");
      if (Objects.nonNull(portNode) && !portNode.isNull()) {
        instance.setPort(portNode.asInt());
      } else if (StringUtils.isNotBlank(instance.getIp())) {
        String[] parts = instance.getIp().split(":");
        if (parts.length == 2 && StringUtils.isNumeric(parts[1])) {
          instance.setIp(parts[0]);
          instance.setPort(Integer.parseInt(parts[1]));
        }
      }
      JsonNode metaNode = node.get("metadata");
      if (Objects.nonNull(metaNode) && metaNode.isObject()) {
        Map<String, String> metadata = new LinkedHashMap<>();
        java.util.Iterator<Map.Entry<String, JsonNode>> fields = metaNode.fields();
        while (fields.hasNext()) {
          Map.Entry<String, JsonNode> entry = fields.next();
          metadata.put(entry.getKey(), entry.getValue().isTextual()
              ? entry.getValue().asText() : entry.getValue().toString());
        }
        instance.setMetadata(metadata);
      }
    } catch (Exception e) {
      log.debug("zookeeper parse instance data failed message={}", e.getMessage());
    }
  }

  private String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return Objects.isNull(value) || value.isNull() ? null : value.asText();
  }
}
