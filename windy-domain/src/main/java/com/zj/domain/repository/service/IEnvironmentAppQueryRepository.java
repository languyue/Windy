package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import java.util.List;

/**
 * 项目环境已部署应用查询
 */
public interface IEnvironmentAppQueryRepository {

  /**
   * 获取环境已部署应用列表
   */
  List<EnvironmentAppBO> getAppsByEnvId(String envId);

  /**
   * 获取环境指定服务应用
   */
  EnvironmentAppBO getApp(String envId, String serviceId);
}
