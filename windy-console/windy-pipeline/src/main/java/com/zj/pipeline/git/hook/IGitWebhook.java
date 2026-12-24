package com.zj.pipeline.git.hook;

import javax.servlet.http.HttpServletRequest;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
public interface IGitWebhook {

  String platform();

  /**
   * 校验签名并解析Webhook事件，验签失败抛出异常
   */
  GitWebhookEvent verifyAndParse(String rawBody, HttpServletRequest request);

  /**
   * 异步处理Webhook事件
   */
  void handleEvent(GitWebhookEvent event);
}
