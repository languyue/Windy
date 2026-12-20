package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 项目环境已部署应用写入
 */
public interface IEnvironmentAppCommandRepository extends IEnvironmentAppQueryRepository,
    ConfigCommandRepository {

  /**
   * 新增或更新应用
   */
  Boolean saveApp(EnvironmentAppBO app);

  /**
   * 删除环境全部应用
   */
  Boolean deleteAppsByEnvId(String envId);
}
