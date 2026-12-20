package com.zj.service.entity;

import lombok.Data;

@Data
public class EnvironmentRenewRequest {

  /**
   * 新的到期时间 yyyy-MM-dd HH:mm:ss 或毫秒时间戳
   */
  private String expireAt;

  /**
   * 续期原因
   */
  private String reason;
}
