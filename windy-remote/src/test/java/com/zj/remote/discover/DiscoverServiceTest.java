package com.zj.remote.discover;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.discover.ServiceInstance;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cloud.client.discovery.DiscoveryClient;

/**
 * 服务发现适配测试：实例字段映射、按 IP 匹配与 console 单实例获取。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class DiscoverServiceTest {

  @Mock
  private DiscoveryClient discoveryClient;

  private DiscoverService discoverService;

  @BeforeEach
  void setUp() {
    discoverService = new DiscoverService(discoveryClient);
  }

  @Test
  void getServiceInstancesShouldMapHostPortAndServiceId() {
    org.springframework.cloud.client.ServiceInstance remote = remoteInstance("WindyMaster",
        "10.0.0.1", 8080);
    when(discoveryClient.getInstances(DiscoverService.WINDY_MASTER))
        .thenReturn(Collections.singletonList(remote));

    List<ServiceInstance> instances = discoverService.getServiceInstances(DiscoverService.WINDY_MASTER);

    assertEquals(1, instances.size());
    ServiceInstance instance = instances.get(0);
    assertEquals("WindyMaster", instance.getServiceId());
    assertEquals("10.0.0.1", instance.getIp());
    assertEquals("10.0.0.1:8080", instance.getHost());
    assertEquals(Integer.valueOf(8080), instance.getPort());
  }

  @Test
  void getWindyMasterByIpShouldMatchByIp() {
    org.springframework.cloud.client.ServiceInstance first = remoteInstance("WindyMaster",
        "10.0.0.1", 8080);
    org.springframework.cloud.client.ServiceInstance second = remoteInstance("WindyMaster",
        "10.0.0.2", 8081);
    when(discoveryClient.getInstances(DiscoverService.WINDY_MASTER))
        .thenReturn(Arrays.asList(first, second));

    ServiceInstance matched = discoverService.getWindyMasterByIp("10.0.0.2");
    assertNotNull(matched);
    assertEquals("10.0.0.2:8081", matched.getHost());

    assertNull(discoverService.getWindyMasterByIp("10.0.0.9"));
    assertNull(discoverService.getWindyMasterByIp(null));
  }

  @Test
  void getWindyClientQueriesShouldUseClientService() {
    org.springframework.cloud.client.ServiceInstance first = remoteInstance("WindyClient",
        "10.0.0.3", 9000);
    when(discoveryClient.getInstances(DiscoverService.WINDY_Client))
        .thenReturn(Collections.singletonList(first));

    ServiceInstance byIp = discoverService.getWindyClientByIp("10.0.0.3");
    assertNotNull(byIp);
    assertEquals("10.0.0.3:9000", byIp.getHost());

    List<ServiceInstance> clientInstances = discoverService.getWindyClientInstances();
    assertEquals(1, clientInstances.size());
    assertEquals("10.0.0.3", clientInstances.get(0).getIp());
  }

  @Test
  void getWindyConsoleInstanceShouldReturnFirstOrNull() {
    when(discoveryClient.getInstances(DiscoverService.WINDY_CONSOLE))
        .thenReturn(Collections.emptyList());
    assertNull(discoverService.getWindyConsoleInstance());

    org.springframework.cloud.client.ServiceInstance first = remoteInstance(DiscoverService.WINDY_CONSOLE,
        "10.0.0.4", 7000);
    org.springframework.cloud.client.ServiceInstance second = remoteInstance(DiscoverService.WINDY_CONSOLE,
        "10.0.0.5", 7001);
    when(discoveryClient.getInstances(DiscoverService.WINDY_CONSOLE))
        .thenReturn(Arrays.asList(first, second));

    ServiceInstance console = discoverService.getWindyConsoleInstance();
    assertNotNull(console);
    assertEquals("10.0.0.4:7000", console.getHost());
  }

  @Test
  void hasInstanceShouldReflectDiscoveryResult() {
    org.springframework.cloud.client.ServiceInstance master = mock(
        org.springframework.cloud.client.ServiceInstance.class);
    when(discoveryClient.getInstances("demo")).thenReturn(Collections.emptyList());
    when(discoveryClient.getInstances("WindyMaster")).thenReturn(Collections.singletonList(master));

    assertFalse(discoverService.hasInstance("demo"));
    assertTrue(discoverService.hasInstance("WindyMaster"));
  }

  private org.springframework.cloud.client.ServiceInstance remoteInstance(String serviceId,
      String host, int port) {
    org.springframework.cloud.client.ServiceInstance instance = mock(
        org.springframework.cloud.client.ServiceInstance.class);
    when(instance.getServiceId()).thenReturn(serviceId);
    when(instance.getHost()).thenReturn(host);
    when(instance.getPort()).thenReturn(port);
    return instance;
  }
}
