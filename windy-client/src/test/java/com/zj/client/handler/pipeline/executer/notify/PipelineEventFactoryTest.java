package com.zj.client.handler.pipeline.executer.notify;

import com.google.common.eventbus.Subscribe;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import com.zj.contract.model.pipeline.node.TaskNode;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 事件总线必须异步派发：调用方只投递，订阅者在独立线程执行。
 *
 * @author guyuelan
 */
public class PipelineEventFactoryTest {

  @Test
  void shouldDispatchEventInDispatchThread() {
    List<String> threadNames = new CopyOnWriteArrayList<>();
    ExecutorService dispatchPool = Executors.newSingleThreadExecutor(runnable -> {
      Thread thread = new Thread(runnable, "test-event-dispatch");
      thread.setDaemon(true);
      return thread;
    });

    try {
      new PipelineEventFactory(Collections.singletonList(new RecordingListener(threadNames)),
          dispatchPool);
      TaskNode taskNode = new TaskNode();
      taskNode.setRecordId("r1");
      PipelineEventFactory.sendNotifyEvent(
          PipelineStatusEvent.builder().taskNode(taskNode).build());

      assertTrue(waitUntil(() -> threadNames.size() == 1), "订阅者应收到事件");
      assertEquals("test-event-dispatch", threadNames.get(0), "事件不应在调用者线程派发");
    } finally {
      dispatchPool.shutdownNow();
    }
  }

  private static boolean waitUntil(java.util.function.BooleanSupplier condition) {
    long deadline = System.currentTimeMillis() + 2000;
    while (System.currentTimeMillis() < deadline) {
      if (condition.getAsBoolean()) {
        return true;
      }
      try {
        Thread.sleep(10);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        return false;
      }
    }
    return false;
  }

  private static class RecordingListener implements IPipelineStatusListener {

    private final List<String> threadNames;

    private RecordingListener(List<String> threadNames) {
      this.threadNames = threadNames;
    }

    @Override
    @Subscribe
    public void statusChange(PipelineStatusEvent event) {
      threadNames.add(Thread.currentThread().getName());
    }
  }
}
