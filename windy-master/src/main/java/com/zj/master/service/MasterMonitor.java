package com.zj.master.service;

import com.zj.contract.model.rpc.MasterCollectDto;
import com.zj.remote.monitor.collector.InstanceCollector;
import com.zj.remote.monitor.collector.PoolMetricsCollector;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import com.zj.master.dispatch.IDispatchExecutor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * @author guyuelan
 * @since 2023/7/4
 */
@Slf4j
@Service
public class MasterMonitor {

  @Value("${windy.master.version}")
  private String masterVersion;
  private final List<IDispatchExecutor> dispatchExecutors;
  private final PoolMetricsCollector poolMetricsCollector;

  public MasterMonitor(List<IDispatchExecutor> dispatchExecutors,
      PoolMetricsCollector poolMetricsCollector) {
    this.dispatchExecutors = dispatchExecutors;
    this.poolMetricsCollector = poolMetricsCollector;
  }

  public MasterCollectDto getInstanceInfo() {
    MasterCollectDto masterCollectDto = new MasterCollectDto();
    PhysicsCollect physics = InstanceCollector.collectPhysics();
    masterCollectDto.setPhysics(physics);
    int count = dispatchExecutors.stream().mapToInt(IDispatchExecutor::getExecuteCount).sum();
    masterCollectDto.setTaskCount(count);
    masterCollectDto.setVersion(masterVersion);
    masterCollectDto.setPoolCollect(collectPoolMetrics());
    return masterCollectDto;
  }

  /**
   * 监控数据采集失败不能把整个实例信息接口带成 500：那样 console 的监控页会连
   * cpu、内存、版本一起看不到，而池指标本来就是排障用的辅助信息
   */
  private ThreadPoolCollect collectPoolMetrics() {
    try {
      return poolMetricsCollector.collect();
    } catch (Exception e) {
      log.warn("collect thread pool metrics error", e);
      return null;
    }
  }
}
