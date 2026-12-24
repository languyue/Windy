package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.WebhookDeliveryBO;
import com.zj.domain.repository.marker.ConfigCommandRepository;

/**
 * Webhook投递去重记录写接口，由console接收Webhook时写入。
 *
 * @author guyuelan
 */
public interface IWebhookDeliveryCommandRepository extends IWebhookDeliveryQueryRepository,
    ConfigCommandRepository {

  /**
   * 首次投递时落库，重复投递返回false
   *
   * @param delivery 投递记录
   * @return 是否首次写入
   */
  boolean saveIfAbsent(WebhookDeliveryBO delivery);

  /**
   * 更新投递处理状态
   *
   * @param platform Git平台
   * @param deliveryId 平台投递唯一ID
   * @param status 处理状态
   * @param message 处理结果说明
   * @return 是否成功
   */
  boolean updateStatus(String platform, String deliveryId, String status, String message);
}
