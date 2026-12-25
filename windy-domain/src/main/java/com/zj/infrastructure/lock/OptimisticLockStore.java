package com.zj.infrastructure.lock;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.zj.infrastructure.entity.po.pipeline.OptimisticLock;
import com.zj.infrastructure.mapper.pipeline.OptimisticLockMapper;
import java.sql.SQLException;
import java.util.List;
import lombok.Data;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.UncategorizedSQLException;
import org.springframework.stereotype.Component;

/**
 * optimistic_lock 表的技术访问门面。
 *
 * <p>这张表是纯技术表，不属于任何业务聚合，所以不进 com.zj.domain.repository 的仓储接口；
 * 但 mapper 与 PO 也只能出现在 com.zj.infrastructure 包里，master 通过本类读写租约。</p>
 *
 * @author guyuelan
 */
@Component
public class OptimisticLockStore {

  private final OptimisticLockMapper lockMapper;

  public OptimisticLockStore(OptimisticLockMapper lockMapper) {
    this.lockMapper = lockMapper;
  }

  /**
   * 读取 bizCode 当前的租约，不存在返回 null
   */
  public LockLease get(String bizCode) {
    List<OptimisticLock> locks = lockMapper.selectList(Wrappers.lambdaQuery(OptimisticLock.class)
        .eq(OptimisticLock::getBizCode, bizCode));
    if (CollectionUtils.isEmpty(locks)) {
      return null;
    }
    return convert(locks.get(0));
  }

  /**
   * 创建租约，bizCode 已被别的节点占用时返回 null
   */
  public LockLease create(String bizCode, String ip, String nodeName, long startTime, long endTime) {
    OptimisticLock lock = new OptimisticLock();
    lock.setBizCode(bizCode);
    lock.setIp(ip);
    lock.setNodeName(nodeName);
    lock.setVersion(1L);
    lock.setStartTime(startTime);
    lock.setEndTime(endTime);
    try {
      if (lockMapper.insert(lock) <= 0) {
        return null;
      }
      return convert(lock);
    } catch (DuplicateKeyException e) {
      return null;
    } catch (UncategorizedSQLException e) {
      if (isUniqueConstraintViolation(e)) {
        return null;
      }
      throw e;
    }
  }

  /**
   * SQLite 的唯一约束冲突不会被 Spring 翻译成 DuplicateKeyException：spring-jdbc 内置的
   * sql-error-codes.xml 没有 SQLite 条目，sqlite-jdbc 只能抛出 errorCode=19 的
   * UncategorizedSQLException，这里按错误信息兜底识别，MySQL 分支仍走上面的翻译异常
   */
  private static boolean isUniqueConstraintViolation(UncategorizedSQLException e) {
    Throwable cause = e.getCause();
    while (cause != null) {
      if (cause instanceof SQLException) {
        String message = cause.getMessage();
        if (message != null && message.contains("UNIQUE constraint failed")) {
          return true;
        }
      }
      cause = cause.getCause();
    }
    return false;
  }

  /**
   * 持有者续租：只有当前持有者（version + ip + node_name 匹配）且租约尚未过期时才能续期，
   * 版本已被推进、持有者不匹配或租约已过期时返回 null
   */
  public LockLease renewOwn(String bizCode, long expectedVersion, String ip, String nodeName,
      long now, long endTime) {
    OptimisticLock lock = new OptimisticLock();
    lock.setVersion(expectedVersion + 1);
    lock.setEndTime(endTime);
    int updated = lockMapper.update(lock, Wrappers.lambdaUpdate(OptimisticLock.class)
        .eq(OptimisticLock::getBizCode, bizCode)
        .eq(OptimisticLock::getVersion, expectedVersion)
        .eq(OptimisticLock::getIp, ip)
        .eq(OptimisticLock::getNodeName, nodeName)
        .gt(OptimisticLock::getEndTime, now));
    return updated > 0 ? buildLease(expectedVersion + 1, ip, nodeName, endTime) : null;
  }

  /**
   * 接管过期租约：只有租约已过期（end_time <= now）才允许按版本号 CAS 接管，
   * 禁止在租约有效期内抢占，接管成功后持有者信息与起止时间改写为新节点
   */
  public LockLease takeover(String bizCode, long expectedVersion, String ip, String nodeName,
      long now, long endTime) {
    OptimisticLock lock = new OptimisticLock();
    lock.setIp(ip);
    lock.setNodeName(nodeName);
    lock.setStartTime(now);
    lock.setEndTime(endTime);
    lock.setVersion(expectedVersion + 1);
    int updated = lockMapper.update(lock, Wrappers.lambdaUpdate(OptimisticLock.class)
        .eq(OptimisticLock::getBizCode, bizCode)
        .eq(OptimisticLock::getVersion, expectedVersion)
        .le(OptimisticLock::getEndTime, now));
    return updated > 0 ? buildLease(expectedVersion + 1, ip, nodeName, endTime) : null;
  }

  /**
   * 按版本号与持有者身份释放租约，只能删除本机当前持有的那一版，不会误删已被接管的锁
   */
  public boolean release(String bizCode, long version, String ip, String nodeName) {
    return lockMapper.delete(Wrappers.lambdaQuery(OptimisticLock.class)
        .eq(OptimisticLock::getBizCode, bizCode)
        .eq(OptimisticLock::getVersion, version)
        .eq(OptimisticLock::getIp, ip)
        .eq(OptimisticLock::getNodeName, nodeName)) > 0;
  }

  private static LockLease convert(OptimisticLock lock) {
    LockLease lease = new LockLease();
    lease.setVersion(lock.getVersion());
    lease.setIp(lock.getIp());
    lease.setNodeName(lock.getNodeName());
    lease.setEndTime(lock.getEndTime());
    return lease;
  }

  private static LockLease buildLease(long version, String ip, String nodeName, long endTime) {
    LockLease lease = new LockLease();
    lease.setVersion(version);
    lease.setIp(ip);
    lease.setNodeName(nodeName);
    lease.setEndTime(endTime);
    return lease;
  }

  /**
   * 租约快照，只含持锁判断需要的字段
   */
  @Data
  public static class LockLease {

    private Long version;

    private String ip;

    private String nodeName;

    private Long endTime;
  }
}
