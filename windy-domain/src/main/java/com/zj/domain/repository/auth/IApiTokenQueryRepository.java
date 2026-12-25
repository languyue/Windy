package com.zj.domain.repository.auth;

import com.zj.domain.entity.bo.auth.ApiTokenBO;
import java.util.List;

/**
 * API Token 的读接口。
 *
 * @author guyuelan
 */
public interface IApiTokenQueryRepository {

  /**
   * 获取用户的所有 token
   * @param userId 用户ID
   * @return token 列表
   */
  List<ApiTokenBO> getTokensByUserId(String userId);

  /**
   * 查询全部 token，userId 为空时返回全量，按创建时间倒序
   * @param userId 用户ID，可为空
   * @return token 列表
   */
  List<ApiTokenBO> getAllTokens(String userId);

  /**
   * 根据 token 标识查询
   * @param tokenId token 标识
   * @return token 信息
   */
  ApiTokenBO getTokenByTokenId(String tokenId);

  /**
   * 根据 token 明文摘要查询
   * @param tokenHash 明文摘要
   * @return token 信息
   */
  ApiTokenBO getTokenByHash(String tokenHash);
}
