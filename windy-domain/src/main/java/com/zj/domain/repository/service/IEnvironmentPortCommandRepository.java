package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentPortBO;
import com.zj.domain.repository.marker.RuntimeCommandRepository;

/**
 * 环境运行态端口写入（仅 master 可写）
 */
public interface IEnvironmentPortCommandRepository extends IEnvironmentPortQueryRepository,
    RuntimeCommandRepository {

  /**
   * 保存端口分配记录
   */
  Boolean savePort(EnvironmentPortBO port);

  /**
   * 释放环境全部端口
   */
  Boolean deletePortsByEnvId(String envId);
}
