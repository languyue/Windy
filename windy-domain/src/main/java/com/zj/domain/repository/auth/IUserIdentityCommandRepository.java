package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.UserIdentityBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * 外部身份绑定的写接口，写 owner 为 windy-console。
 *
 * @author guyuelan
 */
public interface IUserIdentityCommandRepository extends IUserIdentityQueryRepository,
    ConfigCommandRepository {

  /**
   * 创建绑定关系
   * @param identityBO 绑定关系
   * @return 是否成功
   */
  Boolean createIdentity(UserIdentityBO identityBO);

  /**
   * 删除绑定关系
   * @param providerId 提供商标识
   * @param externalId 外部唯一标识
   * @return 是否成功
   */
  Boolean deleteIdentity(String providerId, String externalId);
}
