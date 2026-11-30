package com.zj.common.adapter.monitor;

import com.zj.common.adapter.discover.IInstanceDiscover;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程启动阶段的就绪判断。
 *
 * <p>原来的实现用"bean 创建后经过 30 秒"近似"对端实例已经同步到本地注册表"，
 * 既可能白等，也可能在注册中心不可达时形同虚设。现在改为按事实判断：
 * 本地注册表里能看到对端实例即视为稳定。</p>
 *
 * @author guyuelan
 * @since 2023/5/24
 */
@Slf4j
@Component
public class InstanceMonitor {

  /**
   * 兜底上限：发现服务异常时不能把业务永久挡住，
   * 到期放行让失败暴露到日志里，而不是静默积压
   * */
  private static final long MAX_WAIT_MILLIS = 60000L;

  private final IInstanceDiscover instanceDiscover;
  private final long serviceStartTime = System.currentTimeMillis();

  /**
   * 按对端服务名分别记忆就绪状态，一旦看到实例就不再查询注册表
   * */
  private final Map<String, Boolean> readyServices = new ConcurrentHashMap<>();

  public InstanceMonitor(IInstanceDiscover instanceDiscover) {
    this.instanceDiscover = instanceDiscover;
  }

  /**
   * 对端实例已经出现在本地注册表里即视为稳定。
   *
   * @param serviceId 依赖的对端服务名，例如 client 依赖 WindyMaster
   */
  public boolean isUnStable(String serviceId) {
    if (readyServices.containsKey(serviceId)) {
      return false;
    }
    if (instanceDiscover.hasInstance(serviceId)) {
      readyServices.put(serviceId, Boolean.TRUE);
      return false;
    }
    if (System.currentTimeMillis() - serviceStartTime >= MAX_WAIT_MILLIS) {
      log.warn("instance of {} is not found after {} ms, release the wait", serviceId,
          MAX_WAIT_MILLIS);
      readyServices.put(serviceId, Boolean.TRUE);
      return false;
    }
    return true;
  }
}
