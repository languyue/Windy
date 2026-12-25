package com.zj.infrastructure.entity.po.pipeline;

import lombok.Data;

/**
 * Git平台Webhook投递去重记录。
 *
 * @author guyuelan
 */
@Data
public class WebhookDelivery {

  private Long id;

  /**
   * 平台投递唯一ID
   */
  private String deliveryId;

  /**
   * Git平台 github/gitlab/gitea
   */
  private String platform;

  /**
   * 事件类型
   */
  private String eventType;

  /**
   * 处理状态 RECEIVED/PROCESSED/FAILED
   */
  private String status;

  /**
   * 处理结果说明
   */
  private String message;

  /**
   * 创建时间戳(毫秒)
   */
  private Long createTime;

  /**
   * 更新时间戳(毫秒)
   */
  private Long updateTime;
}
