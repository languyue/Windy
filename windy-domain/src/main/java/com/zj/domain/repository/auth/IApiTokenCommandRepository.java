package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * API Token 的写接口，写 owner 为 windy-console。
 *
 * @author guyuelan
 */
public interface IApiTokenCommandRepository extends IApiTokenQueryRepository, ConfigCommandRepository {

  /**
   * 创建 token
   * @param apiTokenBO token 信息
   * @return 是否成功
   */
  Boolean createToken(ApiTokenBO apiTokenBO);

  /**
   * 更新 token
   * @param apiTokenBO token 信息
   * @return 是否成功
   */
  Boolean updateToken(ApiTokenBO apiTokenBO);

  /**
   * 删除 token
   * @param tokenId token 标识
   * @return 是否成功
   */
  Boolean deleteToken(String tokenId);

  /**
   * 更新最近使用时间
   * @param tokenId token 标识
   * @param lastUsedTime 最近使用时间戳
   * @return 是否成功
   */
  Boolean updateLastUsedTime(String tokenId, Long lastUsedTime);

  /**
   * 吊销指定用户全部有效 token，用于禁用或删除账号时的凭证联动失效
   * @param userId 用户ID
   * @return 是否有 token 被吊销
   */
  Boolean revokeTokensByUserId(String userId);
}
