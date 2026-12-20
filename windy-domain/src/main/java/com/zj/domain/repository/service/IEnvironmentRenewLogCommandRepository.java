package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentRenewLogBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 环境续期日志写入
 */
public interface IEnvironmentRenewLogCommandRepository extends IEnvironmentRenewLogQueryRepository,
    ConfigCommandRepository {

  /**
   * 保存续期日志
   */
  Boolean saveRenewLog(EnvironmentRenewLogBO renewLog);

  /**
   * 删除环境全部续期日志
   */
  Boolean deleteRenewLogsByEnvId(String envId);
}
