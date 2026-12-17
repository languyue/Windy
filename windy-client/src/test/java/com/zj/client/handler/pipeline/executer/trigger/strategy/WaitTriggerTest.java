package com.zj.client.handler.pipeline.executer.trigger.strategy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.pipeline.node.WaitContext;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 等待节点计数的回归：getWaitSize 是监控上的"等待中节点数"，
 * 条目不清会让这个数字只增不减，最终把在途任务数带偏。
 *
 * @author guyuelan
 */
public class WaitTriggerTest {

  private ScheduledExecutorService scheduler;
  private WaitTrigger waitTrigger;

  @BeforeEach
  void setUp() {
    scheduler = Executors.newScheduledThreadPool(1);
    waitTrigger = new WaitTrigger(scheduler);
  }

  @AfterEach
  void tearDown() {
    scheduler.shutdownNow();
  }

  @Test
  void waitSizeShouldDropAfterCountdown() throws InterruptedException {
    TaskNode node = waitNode("r1", 1);
    waitTrigger.triggerRun((WaitContext) node.getRequestContext(), node);
    assertEquals(1, waitTrigger.getWaitSize().intValue(), "注册后要能数到在等待的节点");

    Thread.sleep(1200);
    assertEquals(0, waitTrigger.getWaitSize().intValue(), "到点后必须移除，否则监控数只增不减");
  }

  @Test
  void queryAfterCountdownShouldSucceedEvenIfEntryIsGone() throws InterruptedException {
    TaskNode node = waitNode("r2", 1);
    waitTrigger.triggerRun((WaitContext) node.getRequestContext(), node);
    Thread.sleep(1200);

    //条目已被计时线程移除，queryStatus 读到 null 必须按等待结束处理
    QueryResponseModel response = waitTrigger.queryStatus(null, node);
    assertEquals(ProcessStatus.SUCCESS.getType(), response.getStatus());
  }

  private TaskNode waitNode(String recordId, int waitSeconds) {
    WaitContext context = new WaitContext();
    context.setWaitTime(waitSeconds);
    TaskNode node = new TaskNode();
    node.setRecordId(recordId);
    node.setRequestContext(context);
    return node;
  }
}
