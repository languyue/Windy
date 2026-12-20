package com.zj.domain.entity.bo.service;

import lombok.Data;

@Data
public class EnvironmentPortBO {

  /**
   * 环境Id
   */
  private String envId;

  /**
   * 服务Id
   */
  private String serviceId;

  /**
   * 分配端口
   */
  private Integer port;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
