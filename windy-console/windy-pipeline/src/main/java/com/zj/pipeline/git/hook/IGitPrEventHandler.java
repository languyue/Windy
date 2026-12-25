package com.zj.pipeline.git.hook;

/**
 * PR相关Webhook事件的业务处理入口，由PR服务实现。
 *
 * @author guyuelan
 */
public interface IGitPrEventHandler {

  void handlePrEvent(GitWebhookEvent event);
}
