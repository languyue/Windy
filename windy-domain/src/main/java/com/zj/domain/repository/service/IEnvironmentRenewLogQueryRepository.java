package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentRenewLogBO;
import java.util.List;

/**
 * 环境续期日志查询
 */
public interface IEnvironmentRenewLogQueryRepository {

  /**
   * 获取环境续期日志
   */
  List<EnvironmentRenewLogBO> getRenewLogsByEnvId(String envId);
}
