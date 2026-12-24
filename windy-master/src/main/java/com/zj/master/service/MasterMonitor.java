package com.zj.master.service;

import com.zj.contract.model.rpc.MasterCollectDto;
import com.zj.remote.monitor.collector.ClientUsageCalculator;
import com.zj.remote.monitor.collector.InstanceCollector;
import com.zj.remote.monitor.collector.PoolMetricsCollector;
import com.zj.contract.model.monitor.PhysicsCollect;
import com.zj.contract.model.monitor.ThreadPoolCollect;
import com.zj.master.dispatch.DispatchMetrics;
import com.zj.master.dispatch.IDispatchExecutor;
import com.zj.master.dispatch.pipeline.recovery.ClientLostRecoveryService;
import com.zj.master.dispatch.pipeline.recovery.InFlightNodeRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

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
  private final DispatchMetrics dispatchMetrics;
  private final InFlightNodeRegistry inFlightNodeRegistry;
  private final ClientLostRecoveryService clientLostRecoveryService;

  public MasterMonitor(List<IDispatchExecutor> dispatchExecutors,
      PoolMetricsCollector poolMetricsCollector, DispatchMetrics dispatchMetrics,
      InFlightNodeRegistry inFlightNodeRegistry,
      ClientLostRecoveryService clientLostRecoveryService) {
    this.dispatchExecutors = dispatchExecutors;
    this.poolMetricsCollector = poolMetricsCollector;
    this.dispatchMetrics = dispatchMetrics;
    this.inFlightNodeRegistry = inFlightNodeRegistry;
    this.clientLostRecoveryService = clientLostRecoveryService;
  }

  public MasterCollectDto getInstanceInfo() {
    MasterCollectDto masterCollectDto = new MasterCollectDto();
    PhysicsCollect physics = InstanceCollector.collectPhysics();
    masterCollectDto.setPhysics(physics);
    masterCollectDto.setVersion(masterVersion);

    //在途（已下发等回调）与排队（本实例内存中待下发）分开统计：两者之和才是 master 承载的任务量
    int running = dispatchExecutors.stream()
        .mapToInt(executor -> zeroIfNull(executor.getRunningCount())).sum();
    int pending = dispatchExecutors.stream()
        .mapToInt(executor -> zeroIfNull(executor.getExecuteCount())).sum();
    masterCollectDto.setRunningTaskCount(running);
    masterCollectDto.setPendingTaskCount(pending);
    masterCollectDto.setTaskCount(running + pending);

    ThreadPoolCollect poolCollect = collectPoolMetrics();
    masterCollectDto.setPoolCollect(poolCollect);
    //与 client 同一口径由服务端算好，避免前端各自推导口径漂移
    masterCollectDto.setUsage(ClientUsageCalculator.calculate(poolCollect, 0, 0));

    masterCollectDto.setRecentDispatchAttempts(dispatchMetrics.getRecentAttempts());
    masterCollectDto.setRecentDispatchFailures(dispatchMetrics.getRecentFailures());
    masterCollectDto.setRecentDispatchAvgMs(dispatchMetrics.getRecentAvgLatencyMs());
    masterCollectDto.setLostPendingNodeCount(inFlightNodeRegistry.getLostPendingCount());
    masterCollectDto.setLostRecoveryCount(clientLostRecoveryService.getRecoveryCount());
    return masterCollectDto;
  }

  private int zeroIfNull(Integer value) {
    return Objects.isNull(value) ? 0 : value;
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
