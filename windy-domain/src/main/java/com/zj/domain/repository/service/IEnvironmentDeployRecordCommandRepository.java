package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentDeployRecordBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 环境部署记录写入
 */
public interface IEnvironmentDeployRecordCommandRepository extends
    IEnvironmentDeployRecordQueryRepository, ConfigCommandRepository {

  /**
   * 保存部署记录
   */
  Boolean saveRecord(EnvironmentDeployRecordBO record);

  /**
   * 删除环境全部部署记录
   */
  Boolean deleteRecordsByEnvId(String envId);
}
