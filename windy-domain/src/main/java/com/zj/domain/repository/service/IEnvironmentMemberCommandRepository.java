package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 环境成员写入
 */
public interface IEnvironmentMemberCommandRepository extends IEnvironmentMemberQueryRepository,
    ConfigCommandRepository {

  /**
   * 新增环境成员
   */
  Boolean saveMember(EnvironmentMemberBO member);

  /**
   * 更新成员角色
   */
  Boolean updateMemberRole(String envId, String userId, String role);

  /**
   * 移除环境成员
   */
  Boolean deleteMember(String envId, String userId);

  /**
   * 删除环境全部成员
   */
  Boolean deleteMembersByEnvId(String envId);
}
