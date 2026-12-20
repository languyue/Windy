package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentPortBO;
import java.util.List;

/**
 * 环境运行态端口查询（运行态域，由 master 写入）
 */
public interface IEnvironmentPortQueryRepository {

  /**
   * 获取环境指定服务的分配端口
   */
  EnvironmentPortBO getPort(String envId, String serviceId);

  /**
   * 获取环境全部已分配端口
   */
  List<EnvironmentPortBO> getPortsByEnvId(String envId);
}
