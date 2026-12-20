package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.UserPasswordHistoryBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;
import java.util.List;

/**
 * 用户历史密码仓储，写 owner 为 windy-console。
 *
 * @author guyuelan
 */
public interface IUserPasswordHistoryRepository extends ConfigCommandRepository {

  /**
   * 查询用户最近若干条历史密码摘要，按创建时间倒序
   * @param userId 用户ID
   * @param limit 条数
   * @return 历史密码列表
   */
  List<UserPasswordHistoryBO> getRecentPasswords(String userId, int limit);

  /**
   * 追加一条历史密码摘要
   * @param passwordHistoryBO 历史密码
   * @return 是否成功
   */
  Boolean createPasswordHistory(UserPasswordHistoryBO passwordHistoryBO);

  /**
   * 仅保留用户最近 keepSize 条历史密码，其余删除
   * @param userId 用户ID
   * @param keepSize 保留条数
   * @return 删除条数
   */
  Integer trimPasswords(String userId, int keepSize);

  /**
   * 删除用户全部历史密码
   * @param userId 用户ID
   * @return 删除条数
   */
  Integer deleteByUserId(String userId);
}
