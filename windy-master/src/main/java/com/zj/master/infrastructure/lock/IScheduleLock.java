package com.zj.master.infrastructure.lock;

/**
 * 定时任务互斥锁。
 *
 * 它是调度进程的基础设施而不是领域概念：锁的租期、续期与停机释放都只在 master 侧有意义，
 * 因此从 windy-domain 的仓储层搬到这里。
 *
 * @author guyuelan
 */
public interface IScheduleLock {

  /**
   * 本机是否持有该业务编码的锁，并且仍在租期内
   *
   * @param bizCode 业务编码
   * @return 是否持有
   */
  boolean hasLock(String bizCode);

  /**
   * 尝试持有该业务编码的锁，成功后必须与 {@link #unlock(String)} 成对调用。
   *
   * <p>同一节点内可重入：已持有时会续期并增加持有计数；其他节点只有在租约过期后才能接管，
   * 关键判定以数据库租约为准，不依赖本地缓存。</p>
   *
   * @param bizCode 业务编码
   * @return 是否可以执行本机独占逻辑
   */
  boolean tryLock(String bizCode);

  /**
   * 释放该业务编码的锁，按 version + ip + node_name 精确删除，只删除本机当前持有的那一版
   *
   * @param bizCode 业务编码
   */
  void unlock(String bizCode);
}
