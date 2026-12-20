package com.zj.infrastructure.entity.po.service;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("environment_app")
public class EnvironmentApp {

  private Long id;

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
   * 已部署版本
   */
  private String version;

  /**
   * 部署状态 0 未部署 1 部署中 2 部署成功 3 部署失败
   */
  private Integer deployStatus;

  /**
   * 最近部署时间
   */
  private Long deployTime;

  /**
   * 环境内实例数
   */
  private Integer localInstanceCount;

  /**
   * 兜底实例数
   */
  private Integer fallbackInstanceCount;

  /**
   * 兜底视图同步信息
   */
  private String message;

  /**
   * 创建时间
   */
  private Long createTime;

  /**
   * 修改时间
   */
  private Long updateTime;
}
