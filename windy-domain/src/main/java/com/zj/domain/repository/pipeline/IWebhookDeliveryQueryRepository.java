package com.zj.domain.repository.pipeline;

import com.zj.domain.entity.bo.pipeline.WebhookDeliveryBO;

/**
 * Webhook投递去重记录只读视图。
 *
 * @author guyuelan
 */
public interface IWebhookDeliveryQueryRepository {

  /**
   * 按平台投递ID查询投递记录
   *
   * @param platform Git平台
   * @param deliveryId 平台投递唯一ID
   * @return 投递记录，不存在返回null
   */
  WebhookDeliveryBO getByDeliveryId(String platform, String deliveryId);
}
