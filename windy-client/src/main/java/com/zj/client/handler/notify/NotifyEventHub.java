package com.zj.client.handler.notify;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.support.NodeContextKeys;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 待发送通知的本地队列。
 *
 * <p>业务线程只做 {@link #submit(TaskExecutionNotifyEvent)}，实际发送由消费者线程完成，
 * 避免每条记录都让执行线程等一次 master 的往返。</p>
 *
 * <p>同一记录（executeId + logId + notifyType）在队列里只保留最新一条：
 * 进度类通知只关心最终值，master 侧也是按 ID 覆盖更新。用 LinkedHashMap
 * 保持插入顺序，同 key 覆盖不改变位置，因此 CREATE 一定排在对应的 UPDATE 之前。</p>
 *
 * @author guyuelan
 * @since 2023/5/16
 */
@Slf4j
public class NotifyEventHub {

  /**
   * 队列上限。队列长度由活跃记录数决定，正常远达不到；
   * 触顶说明消费者被长时间阻塞，优先丢进度事件，保留终态
   * */
  private static final int MAX_PENDING = 5000;

  private final LinkedHashMap<String, TaskExecutionNotifyEvent> pending = new LinkedHashMap<>();

  /**
   * 事件的唯一标识：同一个执行点的不同通知类型属于不同事件，
   * 去重、出队、合并都必须按这个键，否则会互相覆盖
   * */
  public static String eventKey(TaskExecutionNotifyEvent event) {
    String key = event.getExecuteId() + "|" + event.getLogId() + "|" + event.getNotifyType();
    //续查上下文通知与普通进度通知是不同的语义（前者需持久化不可被终态前的进度覆盖），单独占一个槽位
    Map<String, Object> context = event.getContext();
    if (Objects.nonNull(context) && context.containsKey(NodeContextKeys.RESUME_CONTEXT)) {
      return key + "|resume";
    }
    return key;
  }

  /**
   * 提交一条通知，不阻塞业务线程
   * */
  public void submit(TaskExecutionNotifyEvent resultEvent) {
    if (Objects.isNull(resultEvent) || Objects.isNull(resultEvent.getNotifyType())) {
      log.warn("receive a notify event without type, skip it");
      return;
    }

    synchronized (pending) {
      pending.put(eventKey(resultEvent), resultEvent);
      if (pending.size() > MAX_PENDING) {
        evictOne();
      }
      pending.notify();
    }
  }

  /**
   * 等待新事件到达，最多等待 timeoutMillis
   *
   * @return true 表示队列里已有待发事件
   * */
  public boolean awaitEvent(long timeoutMillis) {
    synchronized (pending) {
      if (!pending.isEmpty()) {
        return true;
      }
      try {
        pending.wait(timeoutMillis);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
      }
      return !pending.isEmpty();
    }
  }

  /**
   * 按入队顺序取走一批事件。分批而不是一次取空，
   * 是为了让剩余事件在队列里继续合并，避免把马上要过期的事件白白发出去
   * */
  public List<TaskExecutionNotifyEvent> drainBatch(int maxSize) {
    synchronized (pending) {
      if (pending.isEmpty() || maxSize <= 0) {
        return Collections.emptyList();
      }

      List<TaskExecutionNotifyEvent> events = new ArrayList<>(Math.min(maxSize, pending.size()));
      Iterator<Map.Entry<String, TaskExecutionNotifyEvent>> iterator = pending.entrySet().iterator();
      while (iterator.hasNext() && events.size() < maxSize) {
        events.add(iterator.next().getValue());
        iterator.remove();
      }
      return events;
    }
  }

  /**
   * 取走全部待发事件，用于停机前的最后一次刷出
   * */
  public List<TaskExecutionNotifyEvent> drainAll() {
    synchronized (pending) {
      if (pending.isEmpty()) {
        return Collections.emptyList();
      }
      List<TaskExecutionNotifyEvent> events = new ArrayList<>(pending.values());
      pending.clear();
      return events;
    }
  }

  public int size() {
    synchronized (pending) {
      return pending.size();
    }
  }

  private void evictOne() {
    Iterator<Map.Entry<String, TaskExecutionNotifyEvent>> iterator = pending.entrySet().iterator();
    String oldestFinalKey = null;
    while (iterator.hasNext()) {
      Map.Entry<String, TaskExecutionNotifyEvent> entry = iterator.next();
      if (!isFinalEvent(entry.getValue())) {
        log.warn("notify queue is full, drop progress event key={}", entry.getKey());
        iterator.remove();
        return;
      }
      if (Objects.isNull(oldestFinalKey)) {
        oldestFinalKey = entry.getKey();
      }
    }

    //队列里全是终态事件时只能丢最旧的一条，必须留下明确记录
    if (Objects.nonNull(oldestFinalKey)) {
      log.error("notify queue is full of final events, drop the oldest key={}", oldestFinalKey);
      pending.remove(oldestFinalKey);
    }
  }

  private static boolean isFinalEvent(TaskExecutionNotifyEvent event) {
    ProcessStatus status = event.getStatus();
    return Objects.nonNull(status) && ProcessStatus.isCompleteStatus(status.getType());
  }
}
