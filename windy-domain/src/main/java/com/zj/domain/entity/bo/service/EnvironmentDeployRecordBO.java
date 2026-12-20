package com.zj.domain.entity.bo.service;

import lombok.Data;

@Data
public class EnvironmentDeployRecordBO {

  /**
   * 部署记录Id
   */
  private String recordId;

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 服务Id
   */
  private String serviceId;

  /**
   * 服务名称
   */
  private String serviceName;

  /**
   * 版本
   */
  private String version;

  /**
   * 分配的端口
   */
  private Integer port;

  /**
   * 部署状态 0 部署中 1 部署成功 2 部署失败
   */
  private Integer status;

  /**
   * 部署信息
   */
  private String message;

  /**
   * 部署时间
   */
  private Long deployTime;

  /**
   * 创建时间
   */
  private Long createTime;
}
