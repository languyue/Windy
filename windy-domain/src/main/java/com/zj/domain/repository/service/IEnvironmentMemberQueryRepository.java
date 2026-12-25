package com.zj.domain.repository.service;

import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import java.util.List;

/**
 * 环境成员查询
 */
public interface IEnvironmentMemberQueryRepository {

  /**
   * 获取环境成员列表
   */
  List<EnvironmentMemberBO> getMembersByEnvId(String envId);

  /**
   * 获取环境指定成员
   */
  EnvironmentMemberBO getMember(String envId, String userId);
}
