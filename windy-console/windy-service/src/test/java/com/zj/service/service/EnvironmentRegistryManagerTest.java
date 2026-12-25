package com.zj.service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.model.pipeline.RegistryConfig;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 注册中心客户端路由与基线实例镜像回归。
 *
 * @author guyuelan
 */
public class EnvironmentRegistryManagerTest {

  private EnvironmentRegistryClient nacosClient;
  private EnvironmentRegistryClient zkClient;
  private EnvironmentRegistryManager manager;

  @BeforeEach
  void setUp() {
    nacosClient = mock(EnvironmentRegistryClient.class);
    zkClient = mock(EnvironmentRegistryClient.class);
    when(nacosClient.type()).thenReturn("nacos");
    when(zkClient.type()).thenReturn("zookeeper");
    manager = new EnvironmentRegistryManager(Arrays.asList(nacosClient, zkClient));
  }

  @Test
  void constructorShouldSupportNullClientList() {
    EnvironmentRegistryManager empty = new EnvironmentRegistryManager(null);
    assertNull(empty.client("NACOS"));
    assertFalse(empty.isSupported("NACOS"));
    assertFalse(empty.ping(config("NACOS")));
  }

  @Test
  void clientShouldLookupTypeCaseInsensitivelyAndIgnoreBlank() {
    assertSame(nacosClient, manager.client(" nacos "));
    assertSame(zkClient, manager.client("ZooKeeper"));
    assertNull(manager.client(null));
    assertNull(manager.client("  "));
    assertNull(manager.client("EUREKA"));
    assertTrue(manager.isSupported("NACOS"));
    assertFalse(manager.isSupported("EUREKA"));
    assertFalse(manager.isSupported(null));
  }

  @Test
  void operationsShouldDelegateByConfigTypeAndTolerateUnknownType() {
    RegistryConfig nacos = config("NACOS");
    RegistryConfig unknown = config("EUREKA");
    when(nacosClient.ping(nacos)).thenReturn(true);
    when(nacosClient.ensureViewNamespace(nacos, "dev")).thenReturn(true);
    when(nacosClient.listServices(nacos, "dev")).thenReturn(Collections.singletonList("svc"));
    when(nacosClient.listInstances(nacos, "dev", "svc"))
        .thenReturn(Collections.singletonList(new RegistryInstance()));
    when(nacosClient.deregisterInstance(nacos, "dev", "svc", null)).thenReturn(true);

    assertFalse(manager.ping(null));
    assertFalse(manager.ping(unknown));
    assertTrue(manager.ping(nacos));
    assertFalse(manager.ensureViewNamespace(null, "dev"));
    assertFalse(manager.ensureViewNamespace(unknown, "dev"));
    assertTrue(manager.ensureViewNamespace(nacos, "dev"));
    manager.deleteViewNamespace(null, "dev");
    manager.deleteViewNamespace(unknown, "dev");
    manager.deleteViewNamespace(nacos, "dev");
    verify(nacosClient).deleteViewNamespace(nacos, "dev");
    assertEquals(Collections.singletonList("svc"), manager.listServices(nacos, "dev"));
    assertTrue(manager.listServices(null, "dev").isEmpty());
    assertTrue(manager.listServices(unknown, "dev").isEmpty());
    assertEquals(1, manager.listInstances(nacos, "dev", "svc").size());
    assertTrue(manager.listInstances(null, "dev", "svc").isEmpty());
    assertTrue(manager.listInstances(unknown, "dev", "svc").isEmpty());
    assertFalse(manager.deregister(null, "dev", "svc", null));
    assertFalse(manager.deregister(unknown, "dev", "svc", null));
    assertTrue(manager.deregister(nacos, "dev", "svc", null));
  }

  @Test
  void registerMirrorShouldCopyBaselineAndMarkMetadata() {
    RegistryConfig nacos = config("NACOS");
    RegistryInstance baseline = new RegistryInstance();
    baseline.setInstanceId("inst-1");
    baseline.setIp("10.0.0.1");
    baseline.setPort(8080);
    baseline.setWeight(2.0d);
    baseline.setHealthy(false);
    baseline.setEnabled(false);
    baseline.setEphemeral(true);
    baseline.setMirror(false);
    baseline.setData("raw-data");
    baseline.getMetadata().put("version", "1.0");
    when(nacosClient.registerInstance(eq(nacos), eq("dev"), eq("svc"),
        any(RegistryInstance.class))).thenReturn(true);

    boolean result = manager.registerMirror(nacos, "dev", "svc", baseline);

    assertTrue(result);
    ArgumentCaptor<RegistryInstance> captor = ArgumentCaptor.forClass(RegistryInstance.class);
    verify(nacosClient).registerInstance(eq(nacos), eq("dev"), eq("svc"), captor.capture());
    RegistryInstance copy = captor.getValue();
    assertEquals("inst-1", copy.getInstanceId());
    assertEquals("10.0.0.1", copy.getIp());
    assertEquals(Integer.valueOf(8080), copy.getPort());
    assertEquals(Double.valueOf(2.0d), copy.getWeight());
    assertTrue(copy.getHealthy());
    assertTrue(copy.getEnabled());
    assertFalse(copy.getEphemeral());
    assertTrue(copy.getMirror());
    assertEquals("raw-data", copy.getData());
    assertEquals("1.0", copy.getMetadata().get("version"));
    assertEquals("true", copy.getMetadata().get("windy-mirror"));
    assertEquals("dev", copy.getMetadata().get("windy-env"));
  }

  @Test
  void registerMirrorShouldGenerateZookeeperMirrorInstanceId() {
    RegistryConfig zk = config("ZOOKEEPER");
    RegistryInstance generatedId = new RegistryInstance();
    generatedId.setIp("10.0.0.2");
    generatedId.setPort(2181);
    generatedId.setMetadata(null);
    when(zkClient.registerInstance(eq(zk), eq("test"), eq("svc"),
        any(RegistryInstance.class))).thenReturn(true);

    assertTrue(manager.registerMirror(zk, "test", "svc", generatedId));

    RegistryInstance prefixed = new RegistryInstance();
    prefixed.setInstanceId("mirror-node-1");
    prefixed.setIp("10.0.0.3");
    prefixed.setPort(2181);
    manager.registerMirror(zk, "test", "svc", prefixed);

    ArgumentCaptor<RegistryInstance> captor = ArgumentCaptor.forClass(RegistryInstance.class);
    verify(zkClient, times(2)).registerInstance(eq(zk), eq("test"), eq("svc"), captor.capture());
    RegistryInstance copy = captor.getAllValues().get(0);
    assertEquals("mirror-10.0.0.2:2181", copy.getInstanceId());
    assertEquals("true", copy.getMetadata().get("windy-mirror"));
    assertEquals("test", copy.getMetadata().get("windy-env"));
    assertEquals("mirror-node-1", captor.getAllValues().get(1).getInstanceId());
  }

  @Test
  void registerMirrorShouldReturnFalseForMissingClientOrBaseline() {
    assertFalse(manager.registerMirror(null, "dev", "svc", new RegistryInstance()));
    assertFalse(manager.registerMirror(config("EUREKA"), "dev", "svc", new RegistryInstance()));
    assertFalse(manager.registerMirror(config("NACOS"), "dev", "svc", null));
    verify(nacosClient, never()).registerInstance(any(), anyString(), anyString(), any());
  }

  @Test
  void instanceKeyShouldUseInstanceIdForZookeeperAndIpPortForNacos() {
    RegistryInstance instance = new RegistryInstance();
    instance.setInstanceId("node-1");
    instance.setIp("10.0.0.1");
    instance.setPort(8080);

    assertEquals("", manager.instanceKey("NACOS", null));
    assertEquals("node-1", manager.instanceKey("zookeeper", instance));
    assertEquals("10.0.0.1:8080", manager.instanceKey("NACOS", instance));
    assertEquals("", manager.instanceKey("ZOOKEEPER", new RegistryInstance()));
  }

  @Test
  void isMirrorShouldOnlyBeTrueWhenFlagIsTrue() {
    assertFalse(manager.isMirror(null));
    RegistryInstance instance = new RegistryInstance();
    assertFalse(manager.isMirror(instance));
    instance.setMirror(Boolean.FALSE);
    assertFalse(manager.isMirror(instance));
    instance.setMirror(Boolean.TRUE);
    assertTrue(manager.isMirror(instance));
  }

  private RegistryConfig config(String type) {
    RegistryConfig config = new RegistryConfig();
    config.setType(type);
    return config;
  }
}
