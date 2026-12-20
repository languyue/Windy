package com.zj.service.service;

import com.zj.contract.model.pipeline.RegistryConfig;
import java.util.List;

/**
 * 注册中心兜底视图客户端抽象。
 *
 * <p>{@code envCode} 为 null 表示操作基线配置的命名空间；非空表示操作该项目环境的镜像视图
 * （Nacos: {@code windy-{envCode}}，Zookeeper: {@code /windy/{envCode}}）。</p>
 */
public interface EnvironmentRegistryClient {

  /**
   * 注册中心类型：NACOS / ZOOKEEPER
   */
  String type();

  /**
   * 连通性探测
   */
  boolean ping(RegistryConfig config);

  /**
   * 创建项目环境镜像视图命名空间
   */
  boolean ensureViewNamespace(RegistryConfig config, String envCode);

  /**
   * 删除项目环境镜像视图命名空间
   */
  void deleteViewNamespace(RegistryConfig config, String envCode);

  /**
   * 列出命名空间内的服务名
   */
  List<String> listServices(RegistryConfig config, String envCode);

  /**
   * 列出服务实例
   */
  List<RegistryInstance> listInstances(RegistryConfig config, String envCode, String serviceName);

  /**
   * 注册实例
   */
  boolean registerInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance);

  /**
   * 注销实例
   */
  boolean deregisterInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance);
}
