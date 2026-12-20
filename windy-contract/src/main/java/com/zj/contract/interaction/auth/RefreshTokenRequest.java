package com.zj.contract.interaction.auth;

import lombok.Data;

/**
 * 刷新访问凭证请求。
 *
 * @author guyuelan
 */
@Data
public class RefreshTokenRequest {

  private String refreshToken;
}
