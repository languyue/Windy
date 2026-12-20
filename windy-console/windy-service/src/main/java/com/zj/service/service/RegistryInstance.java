package com.zj.service.service;

import java.util.LinkedHashMap;
import java.util.Map;
import lombok.Data;

/**
 * 注册中心实例（Nacos / Zookeeper 通用视图）
 */
@Data
public class RegistryInstance {

  private String instanceId;

  private String ip;

  private Integer port;

  private Double weight;

  private Boolean healthy;

  private Boolean enabled;

  private Boolean ephemeral;

  /**
   * 是否为基线镜像实例
   */
  private Boolean mirror;

  private Map<String, String> metadata = new LinkedHashMap<>();

  /**
   * Zookeeper 节点原始数据
   */
  private String data;
}
