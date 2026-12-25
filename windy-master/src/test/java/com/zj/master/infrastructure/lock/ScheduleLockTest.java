package com.zj.master.infrastructure.lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.infrastructure.lock.OptimisticLockStore;
import com.zj.infrastructure.lock.OptimisticLockStore.LockLease;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 租约式调度锁策略测试：续租校验持有者、过期才允许接管、释放与心跳按当前版本精确操作。
 *
 * @author guyuelan
 */
class ScheduleLockTest {

  private static final String BIZ = "biz-1";
  private static final String BIZ_2 = "biz-2";
  private static final String LOCAL_IP = "127.0.0.1";
  private static final String LOCAL_NODE = "node-1";

  private FakeLockStore store;
  private ScheduleLock lock;

  @BeforeEach
  void setUp() {
    store = new FakeLockStore();
    lock = new ScheduleLock(store, LOCAL_IP, LOCAL_NODE);
  }

  @Test
  void tryLockShouldCreateLeaseWhenAbsent() {
    assertTrue(lock.tryLock(BIZ));
    assertTrue(lock.hasLock(BIZ));
    assertEquals(1L, store.currentLease(BIZ).getVersion());
    assertEquals(LOCAL_IP, store.currentLease(BIZ).getIp());
    assertEquals(LOCAL_NODE, store.currentLease(BIZ).getNodeName());
    assertEquals(1, store.createCount);
  }

  @Test
  void tryLockShouldReturnFalseWhenAnotherNodeHoldsValidLease() {
    store.putLease(BIZ, lease(3L, "10.0.0.2", "node-2", System.currentTimeMillis() + 30_000L));

    assertFalse(lock.tryLock(BIZ));
    assertFalse(lock.hasLock(BIZ));
    assertEquals(0, store.createCount);
    assertEquals(0, store.renewCount);
    assertEquals(0, store.takeoverCount);
  }

  @Test
  void tryLockShouldTakeoverExpiredLease() {
    store.putLease(BIZ, lease(3L, "10.0.0.2", "node-2", System.currentTimeMillis() - 1_000L));

    assertTrue(lock.tryLock(BIZ));
    assertEquals(4L, store.currentLease(BIZ).getVersion());
    assertEquals(LOCAL_IP, store.currentLease(BIZ).getIp());
    assertEquals(LOCAL_NODE, store.currentLease(BIZ).getNodeName());
    assertTrue(store.currentLease(BIZ).getEndTime() > System.currentTimeMillis());
    assertEquals(1, store.takeoverCount);
  }

  @Test
  void tryLockShouldReturnFalseWhenTakeoverCasLoses() {
    store.putLease(BIZ, lease(3L, "10.0.0.2", "node-2", System.currentTimeMillis() - 1_000L));
    store.failTakeover = true;

    assertFalse(lock.tryLock(BIZ));
    assertFalse(lock.hasLock(BIZ));
  }

  @Test
  void secondTryLockShouldRenewOwnLeaseAndUnlockKeepsItUntilLastHold() {
    assertTrue(lock.tryLock(BIZ));
    assertTrue(lock.tryLock(BIZ));
    assertEquals(2L, store.currentLease(BIZ).getVersion());
    assertEquals(1, store.renewCount);

    lock.unlock(BIZ);
    assertNotNull(store.currentLease(BIZ));
    assertTrue(lock.hasLock(BIZ));
    assertEquals(0, store.releaseCount);

    lock.unlock(BIZ);
    assertNull(store.currentLease(BIZ));
    assertFalse(lock.hasLock(BIZ));
    assertEquals(1, store.releaseCount);
  }

  @Test
  void tryLockShouldDropLocalLeaseWhenItWasTakenOverByAnotherNode() {
    assertTrue(lock.tryLock(BIZ));
    store.putLease(BIZ, lease(9L, "10.0.0.9", "node-9", System.currentTimeMillis() + 30_000L));

    assertFalse(lock.tryLock(BIZ));
    assertFalse(lock.hasLock(BIZ));
    assertEquals(0, store.takeoverCount);
  }

  @Test
  void tryLockShouldTakeoverOwnExpiredLeaseWhenNobodyElseTookIt() {
    assertTrue(lock.tryLock(BIZ));
    LockLease current = store.currentLease(BIZ);
    store.putLease(BIZ, lease(current.getVersion(), LOCAL_IP, LOCAL_NODE,
        System.currentTimeMillis() - 1_000L));

    assertTrue(lock.tryLock(BIZ));
    assertEquals(current.getVersion() + 1, store.currentLease(BIZ).getVersion());
    assertEquals(1, store.takeoverCount);
  }

  @Test
  void heartbeatShouldRenewHeldLease() {
    assertTrue(lock.tryLock(BIZ));
    long firstVersion = store.currentLease(BIZ).getVersion();

    lock.renewHeldLocks();

    assertEquals(firstVersion + 1, store.currentLease(BIZ).getVersion());
    assertEquals(1, store.renewCount);
    assertTrue(lock.hasLock(BIZ));
  }

  @Test
  void heartbeatShouldDropLocalLeaseWhenRenewFails() {
    assertTrue(lock.tryLock(BIZ));
    store.failRenew = true;

    lock.renewHeldLocks();

    assertFalse(lock.hasLock(BIZ));
    assertNotNull(store.currentLease(BIZ));
    lock.unlock(BIZ);
    assertEquals(0, store.releaseCount);
  }

  @Test
  void destroyShouldReleaseHeldLeasesWithCurrentVersionAndOwner() {
    assertTrue(lock.tryLock(BIZ));
    assertTrue(lock.tryLock(BIZ_2));
    assertTrue(lock.tryLock(BIZ));
    assertEquals(2L, store.currentLease(BIZ).getVersion());

    lock.destroy();

    assertNull(store.currentLease(BIZ));
    assertNull(store.currentLease(BIZ_2));
    assertFalse(lock.hasLock(BIZ));
    assertEquals(2, store.releaseCount);
  }

  private static LockLease lease(long version, String ip, String nodeName, long endTime) {
    LockLease lease = new LockLease();
    lease.setVersion(version);
    lease.setIp(ip);
    lease.setNodeName(nodeName);
    lease.setEndTime(endTime);
    return lease;
  }

  /**
   * 模拟 optimistic_lock 表语义的内存实现：续租/接管/释放都按 version、ip、node_name、end_time 条件匹配
   */
  private static class FakeLockStore extends OptimisticLockStore {

    private final Map<String, LockLease> leases = new HashMap<>();

    private int createCount;
    private int renewCount;
    private int takeoverCount;
    private int releaseCount;
    private boolean failRenew;
    private boolean failTakeover;

    FakeLockStore() {
      super(null);
    }

    void putLease(String bizCode, LockLease lease) {
      leases.put(bizCode, lease);
    }

    LockLease currentLease(String bizCode) {
      return leases.get(bizCode);
    }

    @Override
    public LockLease get(String bizCode) {
      return copy(leases.get(bizCode));
    }

    @Override
    public LockLease create(String bizCode, String ip, String nodeName, long startTime,
        long endTime) {
      createCount++;
      if (leases.containsKey(bizCode)) {
        return null;
      }
      LockLease created = lease(1L, ip, nodeName, endTime);
      leases.put(bizCode, created);
      return copy(created);
    }

    @Override
    public LockLease renewOwn(String bizCode, long expectedVersion, String ip, String nodeName,
        long now, long endTime) {
      renewCount++;
      LockLease current = leases.get(bizCode);
      if (current == null || failRenew || current.getVersion() != expectedVersion
          || !Objects.equals(current.getIp(), ip)
          || !Objects.equals(current.getNodeName(), nodeName)
          || current.getEndTime() <= now) {
        return null;
      }
      LockLease renewed = lease(current.getVersion() + 1, ip, nodeName, endTime);
      leases.put(bizCode, renewed);
      return copy(renewed);
    }

    @Override
    public LockLease takeover(String bizCode, long expectedVersion, String ip, String nodeName,
        long now, long endTime) {
      takeoverCount++;
      LockLease current = leases.get(bizCode);
      if (failTakeover || current == null || current.getVersion() != expectedVersion
          || current.getEndTime() > now) {
        return null;
      }
      LockLease taken = lease(current.getVersion() + 1, ip, nodeName, endTime);
      leases.put(bizCode, taken);
      return copy(taken);
    }

    @Override
    public boolean release(String bizCode, long version, String ip, String nodeName) {
      releaseCount++;
      LockLease current = leases.get(bizCode);
      if (current == null || current.getVersion() != version
          || !Objects.equals(current.getIp(), ip)
          || !Objects.equals(current.getNodeName(), nodeName)) {
        return false;
      }
      leases.remove(bizCode);
      return true;
    }

    private static LockLease copy(LockLease source) {
      if (source == null) {
        return null;
      }
      return lease(source.getVersion(), source.getIp(), source.getNodeName(), source.getEndTime());
    }
  }
}
