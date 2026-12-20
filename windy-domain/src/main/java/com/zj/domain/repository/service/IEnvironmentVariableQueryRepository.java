package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentVariableBO;
import java.util.List;

/**
 * 环境变量查询
 */
public interface IEnvironmentVariableQueryRepository {

  /**
   * 获取环境全部变量
   */
  List<EnvironmentVariableBO> getVariablesByEnvId(String envId);

  /**
   * 获取环境指定变量
   */
  EnvironmentVariableBO getVariable(String envId, String variableId);

  /**
   * 按变量名获取环境变量
   */
  EnvironmentVariableBO getVariableByKey(String envId, String varKey);
}
