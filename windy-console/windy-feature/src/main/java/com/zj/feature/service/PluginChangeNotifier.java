package com.zj.feature.service;

import com.zj.common.entity.event.PluginChangedEvent;
import com.zj.contract.port.IMasterCommand;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 插件变更事件到运行面的转发。
 *
 * <p>console 启用/删除插件后，等本地事务提交完成才通知 master，
 * 保证 master 回查插件列表时能读到最新数据。通知异步执行，不占用 console 的请求线程；
 * 通知失败只记录日志，client 的定时轮询会兜底，不影响插件本身的可用性。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class PluginChangeNotifier {

  private final IMasterCommand masterCommand;
  private final Executor pluginNotifyPool;

  public PluginChangeNotifier(IMasterCommand masterCommand,
      @Qualifier("pluginNotifyPool") Executor pluginNotifyPool) {
    this.masterCommand = masterCommand;
    this.pluginNotifyPool = pluginNotifyPool;
  }

  /**
   * 事务提交后再通知，避免 master 回查时读到未提交的插件数据；
   * fallbackExecution 让没有开启事务的删除场景同样生效
   *
   * @param event 插件变更事件
   */
  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
  public void onPluginChanged(PluginChangedEvent event) {
    if (Objects.isNull(event)) {
      return;
    }
    log.info("plugin changed reason={}", event.getReason());
    try {
      CompletableFuture.runAsync(() -> {
        try {
          boolean accepted = masterCommand.notifyPluginChanged();
          log.info("notify master plugin changed result={} reason={}", accepted, event.getReason());
        } catch (Exception e) {
          log.error("notify master plugin changed error reason={}", event.getReason(), e);
        }
      }, pluginNotifyPool);
    } catch (TaskRejectedException e) {
      // 变更过于频繁时宁可丢弃通知：client 的定时轮询会兜底，但必须留下日志而不是静默失败
      log.warn("plugin notify rejected, wait for client polling reason={}", event.getReason());
    }
  }
}
