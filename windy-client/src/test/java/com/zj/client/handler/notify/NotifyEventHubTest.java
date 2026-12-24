package com.zj.client.handler.notify;

import com.zj.contract.support.NodeContextKeys;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 通知队列的合并口径回归：同记录只保留最新一条，CREATE 必须排在 UPDATE 之前。
 *
 * @author guyuelan
 */
public class NotifyEventHubTest {

  @Test
  void sameRecordShouldKeepTheLatestEvent() {
    NotifyEventHub hub = new NotifyEventHub();
    hub.submit(event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.RUNNING));
    TaskExecutionNotifyEvent latest = event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.SUCCESS);
    hub.submit(latest);

    List<TaskExecutionNotifyEvent> events = hub.drainAll();
    assertEquals(1, events.size(), "同一记录只应保留一条");
    assertSame(latest, events.get(0), "应保留最后提交的那条");
  }

  @Test
  void createShouldStayAheadOfUpdate() {
    NotifyEventHub hub = new NotifyEventHub();
    hub.submit(event("r1", NotifyType.CREATE_NODE_RECORD, ProcessStatus.RUNNING));
    hub.submit(event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.RUNNING));
    hub.submit(event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.SUCCESS));

    List<TaskExecutionNotifyEvent> events = hub.drainAll();
    assertEquals(2, events.size(), "CREATE 与 UPDATE 是两个独立事件");
    assertEquals(NotifyType.CREATE_NODE_RECORD, events.get(0).getNotifyType(),
        "CREATE 必须先于 UPDATE 到达 master");
    assertEquals(NotifyType.UPDATE_NODE_RECORD, events.get(1).getNotifyType());
    assertEquals(ProcessStatus.SUCCESS, events.get(1).getStatus(), "UPDATE 应合并为最新状态");
  }

  @Test
  void drainBatchShouldRespectLimit() {
    NotifyEventHub hub = new NotifyEventHub();
    IntStream.range(0, 5).forEach(index ->
        hub.submit(event("r" + index, NotifyType.UPDATE_NODE_RECORD, ProcessStatus.SUCCESS)));

    assertEquals(2, hub.drainBatch(2).size());
    assertEquals(3, hub.size(), "剩余事件应留在队列里继续合并");
  }

  @Test
  void overflowShouldDropProgressEventAndKeepFinalOne() {
    NotifyEventHub hub = new NotifyEventHub();
    hub.submit(event("final", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.SUCCESS));
    //队列上限是 5000，构造超限的进度事件触发驱逐
    IntStream.range(0, 5000).forEach(index ->
        hub.submit(event("p" + index, NotifyType.UPDATE_NODE_RECORD, ProcessStatus.RUNNING)));

    List<TaskExecutionNotifyEvent> events = hub.drainAll();
    assertEquals(5000, events.size(), "超出上限后队列应稳定在上限");
    assertTrue(events.stream().anyMatch(event -> "final".equals(event.getExecuteId())),
        "终态事件不能被进度事件挤掉");
  }

  @Test
  void resumeContextEventShouldUseSeparateKey() {
    TaskExecutionNotifyEvent progress = event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.RUNNING);
    TaskExecutionNotifyEvent resume = event("r1", NotifyType.UPDATE_NODE_RECORD, ProcessStatus.RUNNING)
        .context(Collections.singletonMap(NodeContextKeys.RESUME_CONTEXT,
            Collections.singletonMap(NodeContextKeys.TYPE, NodeContextKeys.TYPE_HTTP)));

    assertNotEquals(NotifyEventHub.eventKey(progress), NotifyEventHub.eventKey(resume),
        "续查上下文通知不能被后续进度通知覆盖");
    assertTrue(NotifyEventHub.eventKey(resume).endsWith("|resume"));
  }

  private static TaskExecutionNotifyEvent event(String executeId, NotifyType notifyType, ProcessStatus status) {
    return new TaskExecutionNotifyEvent().executeId(executeId).logId("log-" + executeId)
        .notifyType(notifyType).status(status);
  }
}
