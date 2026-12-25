package com.zj.common.concurrent;

import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * 单层多槽时间轮：固定 tick 推进，任务按绝对到期 tick 放在对应槽位，每次扫槽时按 fireTick 判断是否到期。
 *
 * <p>适合大量"到点触发一次"的延迟任务，调度复杂度 O(1)，不需要为每个任务占一个定时器线程；
 * 到期回调 {@code onDue} 在时间轮线程执行，必须快速返回，真正的耗时逻辑由调用方投递到业务线程池。
 * 同一 taskId 重复调度会覆盖旧任务，避免同一节点出现两条待执行调度。</p>
 *
 * @author guyuelan
 * @since 2026/12/23
 */
@Slf4j
public class TimeWheel<T> implements AutoCloseable {

  public static final long DEFAULT_TICK_MILLIS = 100L;
  public static final int DEFAULT_WHEEL_SIZE = 512;

  private final long tickDurationMillis;
  private final int wheelSize;
  private final Consumer<ScheduledTask<T>> onDue;
  private final List<Map<String, ScheduledTask<T>>> slots;
  private final Map<String, ScheduledTask<T>> taskIndex = new ConcurrentHashMap<>();
  private final Object lock = new Object();
  private final ScheduledExecutorService ticker;
  private final AtomicBoolean started = new AtomicBoolean(false);
  private long currentTick;

  public TimeWheel(Consumer<ScheduledTask<T>> onDue) {
    this(DEFAULT_TICK_MILLIS, DEFAULT_WHEEL_SIZE, onDue);
  }

  public TimeWheel(long tickDurationMillis, int wheelSize, Consumer<ScheduledTask<T>> onDue) {
    if (tickDurationMillis <= 0) {
      throw new IllegalArgumentException("tickDurationMillis must be positive");
    }
    if (wheelSize <= 0) {
      throw new IllegalArgumentException("wheelSize must be positive");
    }
    this.tickDurationMillis = tickDurationMillis;
    this.wheelSize = wheelSize;
    this.onDue = Objects.requireNonNull(onDue, "onDue");
    this.slots = new ArrayList<>(wheelSize);
    for (int i = 0; i < wheelSize; i++) {
      this.slots.add(new HashMap<>());
    }
    this.ticker = Executors.newSingleThreadScheduledExecutor(runnable -> {
      Thread thread = new Thread(runnable, "time-wheel-tick");
      thread.setDaemon(true);
      return thread;
    });
  }

  public void start() {
    if (!started.compareAndSet(false, true)) {
      return;
    }
    ticker.scheduleAtFixedRate(this::tickSafely, tickDurationMillis, tickDurationMillis,
        TimeUnit.MILLISECONDS);
  }

  /**
   * 调度一个延迟任务：同一 taskId 已存在时先取消旧任务再放入新的
   */
  public void schedule(String taskId, String group, long delayMillis, T payload) {
    Objects.requireNonNull(taskId, "taskId");
    long delay = Math.max(delayMillis, 1L);
    synchronized (lock) {
      ScheduledTask<T> existing = taskIndex.remove(taskId);
      if (Objects.nonNull(existing)) {
        slots.get(existing.getSlotIndex()).remove(taskId);
      }
      long ticks = Math.max((delay + tickDurationMillis - 1) / tickDurationMillis, 1L);
      long fireTick = currentTick + ticks;
      int slotIndex = (int) (fireTick % wheelSize);
      ScheduledTask<T> task = new ScheduledTask<>(taskId, group, payload, fireTick, slotIndex);
      slots.get(slotIndex).put(taskId, task);
      taskIndex.put(taskId, task);
    }
  }

  /**
   * 按任务组取消待执行任务，返回被取消的任务，供调用方清理关联上下文
   */
  public List<ScheduledTask<T>> cancelGroup(String group) {
    List<ScheduledTask<T>> cancelled = new ArrayList<>();
    synchronized (lock) {
      Iterator<ScheduledTask<T>> iterator = taskIndex.values().iterator();
      while (iterator.hasNext()) {
        ScheduledTask<T> task = iterator.next();
        if (Objects.equals(group, task.getGroup())) {
          iterator.remove();
          slots.get(task.getSlotIndex()).remove(task.getTaskId());
          cancelled.add(task);
        }
      }
    }
    return cancelled;
  }

  public boolean cancel(String taskId) {
    synchronized (lock) {
      ScheduledTask<T> task = taskIndex.remove(taskId);
      if (Objects.isNull(task)) {
        return false;
      }
      slots.get(task.getSlotIndex()).remove(taskId);
      return true;
    }
  }

  /**
   * 当前等待触发的任务数；已到期正在执行的任务不在其中
   */
  public int pendingSize() {
    return taskIndex.size();
  }

  private void tickSafely() {
    try {
      tick();
    } catch (Throwable throwable) {
      //调度线程不能退出，否则整个时间轮的任务都不再触发
      log.error("time wheel tick error, keep alive", throwable);
    }
  }

  private void tick() {
    List<ScheduledTask<T>> due = new ArrayList<>();
    synchronized (lock) {
      long tick = ++currentTick;
      Map<String, ScheduledTask<T>> bucket = slots.get((int) (tick % wheelSize));
      if (bucket.isEmpty()) {
        return;
      }
      Iterator<Map.Entry<String, ScheduledTask<T>>> iterator = bucket.entrySet().iterator();
      while (iterator.hasNext()) {
        ScheduledTask<T> task = iterator.next().getValue();
        if (task.getFireTick() <= tick) {
          iterator.remove();
          taskIndex.remove(task.getTaskId());
          due.add(task);
        }
      }
    }
    for (ScheduledTask<T> task : due) {
      try {
        onDue.accept(task);
      } catch (Throwable throwable) {
        log.error("time wheel dispatch task error taskId={}", task.getTaskId(), throwable);
      }
    }
  }

  @Override
  public void close() {
    ticker.shutdownNow();
  }

  public static final class ScheduledTask<T> {

    private final String taskId;
    private final String group;
    private final T payload;
    private final long fireTick;
    private final int slotIndex;

    private ScheduledTask(String taskId, String group, T payload, long fireTick, int slotIndex) {
      this.taskId = taskId;
      this.group = group;
      this.payload = payload;
      this.fireTick = fireTick;
      this.slotIndex = slotIndex;
    }

    public String getTaskId() {
      return taskId;
    }

    public String getGroup() {
      return group;
    }

    public T getPayload() {
      return payload;
    }

    public long getFireTick() {
      return fireTick;
    }

    public int getSlotIndex() {
      return slotIndex;
    }
  }
}
