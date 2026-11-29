package com.zj.client.handler.pipeline.executer.notify;

import com.google.common.eventbus.AsyncEventBus;
import com.google.common.eventbus.EventBus;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.RejectedExecutionException;

/**
 * 使用eventBus结偶调用。
 *
 * <p>用 AsyncEventBus 派发：调用方（构建线程、节点执行线程、轮询线程）
 * 只负责投递，不再等订阅者执行完。订阅者在 eventBusPool 的单线程里跑，
 * 保证同一节点的事件顺序与投递顺序一致。</p>
 *
 * @author guyuelan
 * @since 2023/3/30
 */
@Slf4j
@Component
public class PipelineEventFactory {

  /**
   * Spring 创建本 Bean 之前事件总线还没有订阅者，此时投递的事件会静默丢失，
   * 与原来的实现一致；先保留同步总线作为兜底，避免 Bean 未就绪时 NPE
   * */
  private static volatile EventBus eventBus = new EventBus();

  public PipelineEventFactory(List<IPipelineStatusListener> notifyList,
                              @Qualifier("eventBusPool") Executor eventBusPool) {
    eventBus = new AsyncEventBus("pipeline-event-bus", eventBusPool);
    notifyList.forEach(eventBus::register);
    log.info("pipeline event bus use async dispatch, listener size={}", notifyList.size());
  }

  public static void sendNotifyEvent(PipelineStatusEvent event) {
    try {
      eventBus.post(event);
    } catch (RejectedExecutionException e) {
      //派发线程拒绝时不能把异常抛回业务线程，否则一次通知失败会中断整个节点执行
      log.error("post pipeline status event rejected, recordId={}", recordId(event), e);
    }
  }

  private static String recordId(PipelineStatusEvent event) {
    if (Objects.isNull(event) || Objects.isNull(event.getTaskNode())) {
      return null;
    }
    return event.getTaskNode().getRecordId();
  }
}
