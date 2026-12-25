package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 创建 API Token 的返回结果，token 明文仅在此处返回一次。
 *
 * @author guyuelan
 */
@Data
public class CreateApiTokenResult {

  /**
   * token 标识
   */
  private String tokenId;

  /**
   * token 明文，仅创建时返回一次
   */
  private String token;

  /**
   * 过期时间戳，毫秒
   */
  private Long expireTime;
}
