package com.zj.client.service;

import com.zj.client.config.GlobalEnvConfig;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

/**
 * 构建并发槽位：限制同时执行的构建数，每个槽位独占一个本地 maven 仓库分片。
 *
 * <p>槽位数与构建线程池大小一致，真正保证同时跑的 maven 进程数不超过机器承受能力；
 * 槽位同时决定 -Dmaven.repo.local 的分片目录，避免多个 maven 进程并发写同一个仓库</p>
 */
@Slf4j
@Component
public class BuildSlotPool {

  private final BlockingQueue<Integer> slots;
  private final int slotCount;

  public BuildSlotPool(GlobalEnvConfig globalEnvConfig) {
    this.slotCount = Math.max(1, globalEnvConfig.getBuildMaxConcurrency());
    this.slots = new ArrayBlockingQueue<>(slotCount);
    for (int i = 0; i < slotCount; i++) {
      slots.offer(i);
    }
    log.info("build slot pool initialized slotCount={}", slotCount);
  }

  public Integer acquire() throws InterruptedException {
    Integer slot = slots.take();
    log.info("acquired build slot={}", slot);
    return slot;
  }

  public void release(Integer slot) {
    if (Objects.isNull(slot)) {
      return;
    }
    if (!slots.offer(slot)) {
      log.warn("release build slot failed, slot={}", slot);
    }
  }

  public int getSlotCount() {
    return slotCount;
  }
}
