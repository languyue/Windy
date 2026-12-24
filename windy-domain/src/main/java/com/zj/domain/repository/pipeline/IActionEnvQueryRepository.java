package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;

import java.util.List;

/**
 * Action 调用环境查询，供 console 与 master 共用。
 *
 * @author guyuelan
 */
public interface IActionEnvQueryRepository {

  /**
   * 获取全部调用环境
   */
  List<ActionEnvBO> getEnvs();

  /**
   * 获取指定调用环境
   */
  ActionEnvBO getEnv(String envId);

  /**
   * 获取环境全部变量
   */
  List<ActionEnvVarBO> getVariables(String envId);

  /**
   * 按变量名获取环境变量
   */
  ActionEnvVarBO getVariableByKey(String envId, String varKey);
}
