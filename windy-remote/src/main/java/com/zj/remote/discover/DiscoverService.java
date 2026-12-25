package com.zj.remote.discover;

import com.zj.contract.interaction.discover.IInstanceDiscover;
import com.zj.contract.interaction.discover.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/23
 */
@Service
public class DiscoverService implements IInstanceDiscover {

  public static final String WINDY_MASTER = "WindyMaster";
  public static final String WINDY_Client = "WindyClient";
  /**
   * console 进程注册名，取 spring.application.name
   */
  public static final String WINDY_CONSOLE = "Windy";

  private final DiscoveryClient discoveryClient;

  public DiscoverService(DiscoveryClient discoveryClient) {
    this.discoveryClient = discoveryClient;
  }

  public ServiceInstance getWindyMasterByIp( String ip) {
    List<ServiceInstance> serviceInstances = getServiceInstances(WINDY_MASTER);
    return serviceInstances.stream().filter(instance -> Objects.equals(ip, instance.getIp()))
        .findFirst().orElse(null);
  }

  public ServiceInstance getWindyClientByIp( String ip) {
    List<ServiceInstance> serviceInstances = getServiceInstances(WINDY_Client);
    return serviceInstances.stream().filter(instance -> Objects.equals(ip, instance.getIp()))
        .findFirst().orElse(null);
  }

  public List<ServiceInstance> getWindyClientInstances(){
    return getServiceInstances(WINDY_Client);
  }

  /**
   * console 只有一个部署单元，取第一个可用实例即可
   */
  public ServiceInstance getWindyConsoleInstance() {
    List<ServiceInstance> instances = getServiceInstances(WINDY_CONSOLE);
    return instances.stream().findFirst().orElse(null);
  }

  public List<ServiceInstance> getServiceInstances(String serviceId) {
    return discoveryClient.getInstances(serviceId).stream().map(instance -> {
      ServiceInstance serviceInstance = new ServiceInstance();
      serviceInstance.setServiceId(instance.getServiceId());
      serviceInstance.setIp(instance.getHost());
      serviceInstance.setPort(instance.getPort());
      serviceInstance.setHost(instance.getHost() + ":" + instance.getPort());
      return serviceInstance;
    }).collect(Collectors.toList());
  }

  @Override
  public boolean hasInstance(String serviceId) {
    return !discoveryClient.getInstances(serviceId).isEmpty();
  }
}
