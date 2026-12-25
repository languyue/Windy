package com.zj.infrastructure.lock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.infrastructure.entity.po.pipeline.OptimisticLock;
import com.zj.infrastructure.mapper.pipeline.OptimisticLockMapper;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.UncategorizedSQLException;

/**
 * 乐观锁租约访问门面测试：版本推进、唯一约束冲突兜底与非唯一数据库异常透传。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class OptimisticLockStoreTest {

  @Mock
  private OptimisticLockMapper lockMapper;

  private OptimisticLockStore store;

  @BeforeEach
  void setUp() {
    store = new OptimisticLockStore(lockMapper);
  }

  @Test
  void getShouldReturnNullWhenNoLeaseExists() {
    when(lockMapper.selectList(any())).thenReturn(Collections.emptyList());

    assertNull(store.get("biz-empty"));
  }

  @Test
  void getShouldConvertFirstLease() {
    OptimisticLock lock = new OptimisticLock();
    lock.setBizCode("biz-1");
    lock.setIp("127.0.0.1");
    lock.setNodeName("node-1");
    lock.setVersion(3L);
    lock.setEndTime(500L);
    when(lockMapper.selectList(any())).thenReturn(Arrays.asList(lock, new OptimisticLock()));

    OptimisticLockStore.LockLease lease = store.get("biz-1");

    assertEquals(Long.valueOf(3L), lease.getVersion());
    assertEquals("127.0.0.1", lease.getIp());
    assertEquals("node-1", lease.getNodeName());
    assertEquals(Long.valueOf(500L), lease.getEndTime());
  }

  @Test
  void createShouldInsertVersionOneAndReturnLease() {
    when(lockMapper.insert(any(OptimisticLock.class))).thenReturn(1);

    OptimisticLockStore.LockLease lease = store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L);

    assertEquals(Long.valueOf(1L), lease.getVersion());
    assertEquals("127.0.0.1", lease.getIp());
    assertEquals(Long.valueOf(200L), lease.getEndTime());

    ArgumentCaptor<OptimisticLock> captor = ArgumentCaptor.forClass(OptimisticLock.class);
    verify(lockMapper).insert(captor.capture());
    OptimisticLock inserted = captor.getValue();
    assertEquals("biz-1", inserted.getBizCode());
    assertEquals("127.0.0.1", inserted.getIp());
    assertEquals("node-1", inserted.getNodeName());
    assertEquals(Long.valueOf(1L), inserted.getVersion());
    assertEquals(Long.valueOf(100L), inserted.getStartTime());
    assertEquals(Long.valueOf(200L), inserted.getEndTime());
  }

  @Test
  void createShouldReturnNullWhenInsertAffectsNothing() {
    when(lockMapper.insert(any(OptimisticLock.class))).thenReturn(0);

    assertNull(store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L));
  }

  @Test
  void createShouldReturnNullOnDuplicateKeyException() {
    when(lockMapper.insert(any(OptimisticLock.class)))
        .thenThrow(new DuplicateKeyException("duplicate bizCode"));

    assertNull(store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L));
  }

  @Test
  void createShouldReturnNullOnSqliteUniqueConstraintViolation() {
    UncategorizedSQLException conflict = new UncategorizedSQLException("insert", null,
        new SQLException("UNIQUE constraint failed: optimistic_lock.biz_code"));
    when(lockMapper.insert(any(OptimisticLock.class))).thenThrow(conflict);

    assertNull(store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L));
  }

  @Test
  void createShouldReturnNullWhenUniqueConstraintIsNestedInCauseChain() {
    SQLException nested = new SQLException("UNIQUE constraint failed: optimistic_lock.biz_code");
    UncategorizedSQLException conflict = new UncategorizedSQLException("insert", null,
        new SQLException("wrapped", nested));
    when(lockMapper.insert(any(OptimisticLock.class))).thenThrow(conflict);

    assertNull(store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L));
  }

  @Test
  void createShouldPropagateNonUniqueDatabaseFailure() {
    UncategorizedSQLException failure = new UncategorizedSQLException("insert", null,
        new SQLException("disk I/O error"));
    when(lockMapper.insert(any(OptimisticLock.class))).thenThrow(failure);

    UncategorizedSQLException thrown = assertThrows(UncategorizedSQLException.class,
        () -> store.create("biz-1", "127.0.0.1", "node-1", 100L, 200L));

    assertEquals(failure, thrown);
  }

  @Test
  void renewOwnShouldAdvanceVersionWhenOwnerMatches() {
    when(lockMapper.update(any(OptimisticLock.class), any())).thenReturn(1);

    OptimisticLockStore.LockLease lease = store.renewOwn("biz-1", 4L, "127.0.0.2", "node-2",
        300L, 400L);

    assertEquals(Long.valueOf(5L), lease.getVersion());
    assertEquals("127.0.0.2", lease.getIp());
    assertEquals("node-2", lease.getNodeName());
    assertEquals(Long.valueOf(400L), lease.getEndTime());

    ArgumentCaptor<OptimisticLock> captor = ArgumentCaptor.forClass(OptimisticLock.class);
    verify(lockMapper).update(captor.capture(), any());
    OptimisticLock updated = captor.getValue();
    assertEquals(Long.valueOf(400L), updated.getEndTime());
    assertEquals(Long.valueOf(5L), updated.getVersion());
  }

  @Test
  void renewOwnShouldReturnNullWhenVersionHasBeenAdvancedOrLeaseExpired() {
    when(lockMapper.update(any(OptimisticLock.class), any())).thenReturn(0);

    assertNull(store.renewOwn("biz-1", 4L, "127.0.0.2", "node-2", 300L, 400L));
  }

  @Test
  void takeoverShouldRewriteOwnerAndTimesWhenLeaseExpired() {
    when(lockMapper.update(any(OptimisticLock.class), any())).thenReturn(1);

    OptimisticLockStore.LockLease lease = store.takeover("biz-1", 4L, "127.0.0.3", "node-3",
        500L, 600L);

    assertEquals(Long.valueOf(5L), lease.getVersion());
    assertEquals("127.0.0.3", lease.getIp());
    assertEquals("node-3", lease.getNodeName());
    assertEquals(Long.valueOf(600L), lease.getEndTime());

    ArgumentCaptor<OptimisticLock> captor = ArgumentCaptor.forClass(OptimisticLock.class);
    verify(lockMapper).update(captor.capture(), any());
    OptimisticLock updated = captor.getValue();
    assertEquals("127.0.0.3", updated.getIp());
    assertEquals("node-3", updated.getNodeName());
    assertEquals(Long.valueOf(500L), updated.getStartTime());
    assertEquals(Long.valueOf(600L), updated.getEndTime());
    assertEquals(Long.valueOf(5L), updated.getVersion());
  }

  @Test
  void takeoverShouldReturnNullWhenCasLoses() {
    when(lockMapper.update(any(OptimisticLock.class), any())).thenReturn(0);

    assertNull(store.takeover("biz-1", 4L, "127.0.0.3", "node-3", 500L, 600L));
  }

  @Test
  void releaseShouldDeleteByVersionAndOwner() {
    when(lockMapper.delete(any())).thenReturn(1);

    assertTrue(store.release("biz-1", 4L, "127.0.0.2", "node-2"));
  }

  @Test
  void releaseShouldReturnFalseWhenNothingMatched() {
    when(lockMapper.delete(any())).thenReturn(0);

    assertFalse(store.release("biz-1", 4L, "127.0.0.2", "node-2"));
  }
}
