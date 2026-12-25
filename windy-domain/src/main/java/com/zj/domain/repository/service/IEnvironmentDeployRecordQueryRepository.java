package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentDeployRecordBO;
import java.util.List;

/**
 * 环境部署记录查询
 */
public interface IEnvironmentDeployRecordQueryRepository {

  /**
   * 获取环境部署记录
   */
  List<EnvironmentDeployRecordBO> getRecordsByEnvId(String envId);

  /**
   * 按记录ID获取部署记录
   */
  EnvironmentDeployRecordBO getRecordByRecordId(String recordId);
}
