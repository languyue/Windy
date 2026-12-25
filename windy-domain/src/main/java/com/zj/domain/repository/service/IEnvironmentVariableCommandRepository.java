package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentVariableBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 环境变量写入
 */
public interface IEnvironmentVariableCommandRepository extends IEnvironmentVariableQueryRepository,
    ConfigCommandRepository {

  /**
   * 新增环境变量
   */
  Boolean saveVariable(EnvironmentVariableBO variable);

  /**
   * 更新环境变量
   */
  Boolean updateVariable(EnvironmentVariableBO variable);

  /**
   * 删除环境变量
   */
  Boolean deleteVariable(String envId, String variableId);

  /**
   * 删除环境全部变量
   */
  Boolean deleteVariablesByEnvId(String envId);
}
