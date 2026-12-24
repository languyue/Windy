package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * Action 调用环境写入，唯一写 owner 是 console。
 *
 * @author guyuelan
 */
public interface IActionEnvCommandRepository extends IActionEnvQueryRepository,
    ConfigCommandRepository {

  /**
   * 新增调用环境
   */
  Boolean saveEnv(ActionEnvBO env);

  /**
   * 更新调用环境
   */
  Boolean updateEnv(ActionEnvBO env);

  /**
   * 删除调用环境
   */
  Boolean deleteEnv(String envId);

  /**
   * 新增环境变量
   */
  Boolean saveVariable(ActionEnvVarBO variable);

  /**
   * 更新环境变量
   */
  Boolean updateVariable(ActionEnvVarBO variable);

  /**
   * 删除环境变量
   */
  Boolean deleteVariable(String envId, String variableId);

  /**
   * 删除环境全部变量
   */
  Boolean deleteVariablesByEnvId(String envId);
}
