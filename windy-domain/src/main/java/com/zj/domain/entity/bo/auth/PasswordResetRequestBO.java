package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 忘记密码找回申请。
 *
 * @author guyuelan
 */
@Data
public class PasswordResetRequestBO {

  private String requestId;

  private String userId;

  private String userName;

  /**
   * 处理状态 0 待处理 1 已完成 2 已取消
   */
  private Integer status;

  private String requestIp;

  private String handleBy;

  /**
   * 处理人昵称
   */
  private String handleByName;

  private String remark;

  private Long createTime;

  private Long updateTime;
}
