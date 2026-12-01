package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.UserIdentityBO;
import java.util.List;

/**
 * 外部身份绑定的读接口。
 *
 * @author guyuelan
 */
public interface IUserIdentityQueryRepository {

  /**
   * 根据提供商与外部唯一标识查询绑定关系
   * @param providerId 提供商标识
   * @param externalId 外部唯一标识
   * @return 绑定关系
   */
  UserIdentityBO getIdentity(String providerId, String externalId);

  /**
   * 获取用户的全部绑定关系
   * @param userId 用户ID
   * @return 绑定关系列表
   */
  List<UserIdentityBO> getIdentitiesByUserId(String userId);
}
