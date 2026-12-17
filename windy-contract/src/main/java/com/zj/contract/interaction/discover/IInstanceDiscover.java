package com.zj.contract.interaction.discover;

/**
 * 判断依赖的对端服务是否已经被发现客户端缓存到本地。
 *
 * <p>启动阶段能否拿到对端实例 IP 取决于注册表是否同步完成，
 * 这是业务的真实前置条件，而不是一个固定的等待时间。</p>
 *
 * @author guyuelan
 * @since 2023/5/23
 */
public interface IInstanceDiscover {

  /**
   * 对端服务是否至少有一个实例已经出现在本地注册表里
   *
   * @param serviceId 注册中心里的服务名
   * @return 本地注册表能看到实例时返回 true
   */
  boolean hasInstance(String serviceId);
}
