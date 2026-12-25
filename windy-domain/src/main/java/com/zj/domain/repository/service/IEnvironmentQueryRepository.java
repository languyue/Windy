package com.zj.domain.repository.service;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import java.util.List;

/**
 * @author guyuelan
 */
public interface IEnvironmentQueryRepository {

  /**
   * 分页获取环境列表
   *
   * @param category 环境类别 1 统一环境 2 项目环境
   * @param includeArchived 是否包含已归档
   * @param page 页码
   * @param size 每页数量
   * @param name 环境名称关键字
   * @return 环境列表
   */
  PageSize<DeployEnvironmentBO> getEnvPage(Integer category, boolean includeArchived, Integer page,
      Integer size, String name);

  /**
   * 获取环境
   *
   * @param envId 环境ID
   * @return 环境信息
   */
  DeployEnvironmentBO getEnvironment(String envId);

  /**
   * 获取可选环境：可用状态的统一环境与项目环境
   *
   * @return 环境列表
   */
  List<DeployEnvironmentBO> getSelectableEnvs();

  /**
   * 获取全部可用统一环境
   *
   * @return 环境列表
   */
  List<DeployEnvironmentBO> getUnifiedActiveEnvs();

  /**
   * 按名称获取未归档环境
   *
   * @param envName 环境名称
   * @return 环境信息
   */
  DeployEnvironmentBO getUnArchivedEnvByName(String envName);

  /**
   * 按编码获取环境（包含已归档，编码全局唯一且归档不复用）
   *
   * @param envCode 环境编码
   * @return 环境信息
   */
  DeployEnvironmentBO getEnvByCode(String envCode);

  /**
   * 获取基线环境下的未归档项目环境
   *
   * @param baselineEnvId 基线环境ID
   * @return 项目环境列表
   */
  List<DeployEnvironmentBO> getProjectsByBaseline(String baselineEnvId);

  /**
   * 获取已到期且未归档的项目环境
   *
   * @param now 当前时间
   * @return 项目环境列表
   */
  List<DeployEnvironmentBO> getExpiredProjects(long now);

  /**
   * 获取全部未归档项目环境
   *
   * @return 项目环境列表
   */
  List<DeployEnvironmentBO> getAllUnArchivedProjects();
}
