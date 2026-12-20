package com.zj.domain.repository.auth;

import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.UserBO;
import java.util.List;
import com.zj.domain.repository.marker.ConfigCommandRepository;


/**
 * @author guyuelan
 */
public interface IUserCommandRepository extends IUserQueryRepository, ConfigCommandRepository {

  /**
  * 创建用户
  * @param userBO 用户信息
  * @return 是否成功
  */
  Boolean createUser(UserBO userBO);

  /**
  * 更新用户
  * @param userBO 用户信息
  * @return 是否成功
  */
  Boolean updateUser(UserBO userBO);

  /**
  * 删除用户
  * @param userId 用户ID
  * @return 是否成功
  */
  Boolean deleteUser(String userId);

  /**
   * 记录登录成功信息（最后登录时间/IP）
   * @param userId 用户ID
   * @param loginIp 登录IP
   * @param loginTime 登录时间戳（毫秒）
   */
  void updateLoginSuccess(String userId, String loginIp, long loginTime);

  /**
   * 更新账号锁定截止时间，传 null 表示解锁
   * @param userId 用户ID
   * @param lockUntil 锁定截止时间戳（毫秒），null 表示无锁
   */
  void updateLockUntil(String userId, Long lockUntil);

  /**
   * 更新临时密码过期时间，传 null 表示清除
   * @param userId 用户ID
   * @param expireTime 过期时间戳（毫秒）
   */
  void updatePasswordExpireTime(String userId, Long expireTime);

  /**
   * 更新两步验证状态
   * @param userId 用户ID
   * @param mfaEnabled 是否启用 1 是 0 否
   * @param mfaSecret 密钥，停用时传 null
   * @param mfaLastUsedStep 最近使用的时间步，停用时传 null
   */
  void updateMfaState(String userId, Integer mfaEnabled, String mfaSecret, Long mfaLastUsedStep);

}
