package com.zj.master.infrastructure.lock;

import com.zj.common.utils.IpUtils;
import com.zj.infrastructure.lock.OptimisticLockStore;
import com.zj.infrastructure.lock.OptimisticLockStore.LockLease;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 基于 optimistic_lock 表的租约式互斥锁，本机持有一份正在执行的锁。
 *
 * <p>租约 60 秒，持有期间由心跳线程每 20 秒续租一次；续租只允许当前持有者按
 * version + ip + node_name 续期，其他节点只有在租约过期后才能按 version 接管，
 * 避免租约有效期内被抢占导致双节点并发。释放按 version + ip + node_name 精确删除，
 * 不会误删已被其他节点接管的锁。</p>
 *
 * <p>tryLock 与 unlock 成对使用，同一节点内可重入：重复 tryLock 只增加本机持有计数，
 * 最后一次 unlock 才真正删除租约；关键判定每次都访问数据库，本地缓存只用于心跳续租。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class ScheduleLock implements IScheduleLock, DisposableBean {

  /**
   * 锁租期，单位毫秒
   */
  static final long LEASE_MILLIS = 60 * 1000L;

  /**
   * 心跳续租间隔，取租期三分之一，保证租约到期前至少完成两次续租
   */
  static final long RENEW_INTERVAL_MILLIS = LEASE_MILLIS / 3;

  private final OptimisticLockStore lockStore;

  private final String localIp;

  private final String nodeName;

  /**
   * 本机当前持有的锁，bizCode -> 最新租约与重入计数
   */
  private final Map<String, HeldLease> holdLocks = new ConcurrentHashMap<>();

  private final ScheduledExecutorService heartbeatExecutor = Executors
      .newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "schedule-lock-heartbeat");
        thread.setDaemon(true);
        return thread;
      });

  @Autowired
  public ScheduleLock(OptimisticLockStore lockStore) {
    this(lockStore, IpUtils.getLocalIP(), IpUtils.getHostName());
  }

  ScheduleLock(OptimisticLockStore lockStore, String localIp, String nodeName) {
    this.lockStore = lockStore;
    this.localIp = localIp;
    this.nodeName = nodeName;
  }

  @PostConstruct
  public void startHeartbeat() {
    heartbeatExecutor.scheduleWithFixedDelay(this::safeRenewHeldLocks, RENEW_INTERVAL_MILLIS,
        RENEW_INTERVAL_MILLIS, TimeUnit.MILLISECONDS);
  }

  @Override
  public synchronized boolean hasLock(String bizCode) {
    HeldLease held = holdLocks.get(bizCode);
    if (Objects.isNull(held)) {
      return false;
    }
    return held.lease.getEndTime() > System.currentTimeMillis();
  }

  @Override
  public synchronized boolean tryLock(String bizCode) {
    try {
      HeldLease held = holdLocks.get(bizCode);
      if (Objects.nonNull(held) && renewHeld(bizCode, held)) {
        held.holdCount++;
        return true;
      }

      long now = System.currentTimeMillis();
      LockLease lease = lockStore.get(bizCode);
      if (Objects.isNull(lease)) {
        return createLock(bizCode, now);
      }
      if (lease.getEndTime() > now) {
        //租约仍在有效期内且不在本机持有列表中，说明锁在别的节点手里，禁止到期前抢占
        return false;
      }

      LockLease taken = lockStore.takeover(bizCode, lease.getVersion(), localIp, nodeName, now,
          now + LEASE_MILLIS);
      if (Objects.isNull(taken)) {
        log.info("takeover schedule lock failed bizCode={}", bizCode);
        return false;
      }
      holdLocks.put(bizCode, new HeldLease(taken));
      log.info("lock takeover result=true bizCode={}", bizCode);
      return true;
    } catch (Exception e) {
      log.error("try schedule lock error bizCode={}", bizCode, e);
      return false;
    }
  }

  @Override
  public synchronized void unlock(String bizCode) {
    HeldLease held = holdLocks.get(bizCode);
    if (Objects.isNull(held)) {
      return;
    }
    if (held.holdCount > 1) {
      held.holdCount--;
      return;
    }
    holdLocks.remove(bizCode);
    try {
      lockStore.release(bizCode, held.lease.getVersion(), localIp, nodeName);
    } catch (Exception e) {
      //释放失败不影响正确性：不再续租后租约最多一个租期内自然过期
      log.warn("release schedule lock failed bizCode={}", bizCode, e);
    }
  }

  private boolean createLock(String bizCode, long now) {
    LockLease created = lockStore.create(bizCode, localIp, nodeName, now, now + LEASE_MILLIS);
    if (Objects.isNull(created)) {
      log.info("other node lock the bizCode={}", bizCode);
      return false;
    }
    holdLocks.put(bizCode, new HeldLease(created));
    log.info("lock result=true bizCode={}", bizCode);
    return true;
  }

  /**
   * 续租本机持有的锁，续租失败说明租约已过期或被其他节点接管，作废本地缓存
   */
  private boolean renewHeld(String bizCode, HeldLease held) {
    long now = System.currentTimeMillis();
    LockLease renewed = lockStore.renewOwn(bizCode, held.lease.getVersion(), localIp, nodeName,
        now, now + LEASE_MILLIS);
    if (Objects.isNull(renewed)) {
      holdLocks.remove(bizCode);
      log.warn("renew schedule lock failed, local lease dropped bizCode={}", bizCode);
      return false;
    }
    held.lease = renewed;
    return true;
  }

  private void safeRenewHeldLocks() {
    try {
      renewHeldLocks();
    } catch (Exception e) {
      log.error("schedule lock heartbeat error", e);
    }
  }

  void renewHeldLocks() {
    List<String> lockKeys = new ArrayList<>(holdLocks.keySet());
    for (String bizCode : lockKeys) {
      synchronized (this) {
        HeldLease held = holdLocks.get(bizCode);
        if (Objects.nonNull(held)) {
          renewHeld(bizCode, held);
        }
      }
    }
  }

  @Override
  public void destroy() {
    heartbeatExecutor.shutdownNow();
    List<String> lockKeys = new ArrayList<>(holdLocks.keySet());
    for (String bizCode : lockKeys) {
      HeldLease held;
      synchronized (this) {
        held = holdLocks.remove(bizCode);
      }
      if (Objects.isNull(held)) {
        continue;
      }
      try {
        boolean released = lockStore.release(bizCode, held.lease.getVersion(), localIp, nodeName);
        log.info("release biz code={} version={} result={}", bizCode, held.lease.getVersion(),
            released);
      } catch (Exception e) {
        log.warn("release schedule lock on destroy failed bizCode={}", bizCode, e);
      }
    }
  }

  /**
   * 本机持有的一个租约及同节点重入计数
   */
  private static final class HeldLease {

    private LockLease lease;

    private int holdCount = 1;

    private HeldLease(LockLease lease) {
      this.lease = lease;
    }
  }
}
