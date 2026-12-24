package com.zj.infrastructure.repository.pipeline;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.WebhookDeliveryBO;
import com.zj.domain.repository.pipeline.IWebhookDeliveryCommandRepository;
import com.zj.infrastructure.entity.po.pipeline.WebhookDelivery;
import com.zj.infrastructure.mapper.pipeline.WebhookDeliveryMapper;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * Webhook投递去重记录仓储实现。
 *
 * @author guyuelan
 */
@Slf4j
@Repository
public class WebhookDeliveryRepository extends ServiceImpl<WebhookDeliveryMapper, WebhookDelivery>
    implements IWebhookDeliveryCommandRepository {

  @Override
  public WebhookDeliveryBO getByDeliveryId(String platform, String deliveryId) {
    if (StringUtils.isBlank(platform) || StringUtils.isBlank(deliveryId)) {
      return null;
    }
    WebhookDelivery delivery = getOne(Wrappers.lambdaQuery(WebhookDelivery.class)
        .eq(WebhookDelivery::getPlatform, platform)
        .eq(WebhookDelivery::getDeliveryId, deliveryId));
    return Objects.isNull(delivery) ? null : OrikaUtil.convert(delivery, WebhookDeliveryBO.class);
  }

  @Override
  public boolean saveIfAbsent(WebhookDeliveryBO delivery) {
    if (Objects.isNull(delivery) || StringUtils.isBlank(delivery.getPlatform())
        || StringUtils.isBlank(delivery.getDeliveryId())) {
      return false;
    }
    if (Objects.nonNull(getByDeliveryId(delivery.getPlatform(), delivery.getDeliveryId()))) {
      return false;
    }
    try {
      WebhookDelivery record = OrikaUtil.convert(delivery, WebhookDelivery.class);
      long dateNow = System.currentTimeMillis();
      if (Objects.isNull(record.getCreateTime())) {
        record.setCreateTime(dateNow);
      }
      record.setUpdateTime(dateNow);
      return save(record);
    } catch (RuntimeException e) {
      //并发投递同一delivery时由唯一索引兜底
      if (Objects.nonNull(getByDeliveryId(delivery.getPlatform(), delivery.getDeliveryId()))) {
        log.info("duplicate webhook delivery ignored, platform={}, deliveryId={}",
            delivery.getPlatform(), delivery.getDeliveryId());
        return false;
      }
      throw e;
    }
  }

  @Override
  public boolean updateStatus(String platform, String deliveryId, String status, String message) {
    if (StringUtils.isBlank(platform) || StringUtils.isBlank(deliveryId)) {
      return false;
    }
    return baseMapper.update(null, Wrappers.lambdaUpdate(WebhookDelivery.class)
        .set(WebhookDelivery::getStatus, status)
        .set(WebhookDelivery::getMessage, message)
        .set(WebhookDelivery::getUpdateTime, System.currentTimeMillis())
        .eq(WebhookDelivery::getPlatform, platform)
        .eq(WebhookDelivery::getDeliveryId, deliveryId)) > 0;
  }
}
