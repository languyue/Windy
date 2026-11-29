package com.zj.master.schedule;

import com.netflix.appinfo.InstanceInfo;
import com.netflix.discovery.shared.Application;
import com.netflix.eureka.registry.PeerAwareInstanceRegistry;
import com.zj.remote.discover.DiscoverService;
import com.zj.common.adapter.monitor.InstanceMonitor;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.TraceUtils;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.master.dispatch.Dispatcher;
import com.zj.master.infrastructure.lock.IScheduleLock;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/11
 */
@Slf4j
@Component
public class DispatchLogSchedule {

  public static final String RESUME_DISPATCH_LOG_SCHEDULE = "resume_dispatch_log_schedule";
  public static final int MAX_REDO_TIMEOUT = 1000 * 60 * 60;

  /**
   * 续约间隔 10 秒，连续 3 个周期没有心跳即判定节点死亡。
   * 与 eureka.instance.lease-renewal-interval-in-seconds 对齐
   * */
  private static final long LEASE_EXPIRE_MILLIS = 30 * 1000L;

  private final IDispatchLogCommandRepository taskLogRepository;
  private final ISubDispatchLogCommandRepository subDispatchLogRepository;
  private final PeerAwareInstanceRegistry instanceRegistry;
  private final InstanceMonitor instanceMonitor;
  private final Dispatcher dispatcher;
  private final IScheduleLock scheduleLock;

  public DispatchLogSchedule(IDispatchLogCommandRepository taskLogRepository,
                             ISubDispatchLogCommandRepository subDispatchLogRepository,
                             PeerAwareInstanceRegistry instanceRegistry, InstanceMonitor instanceMonitor,
                             Dispatcher dispatcher, IScheduleLock scheduleLock) {
    this.taskLogRepository = taskLogRepository;
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.instanceRegistry = instanceRegistry;
    this.instanceMonitor = instanceMonitor;
    this.dispatcher = dispatcher;
    this.scheduleLock = scheduleLock;
  }

  @Scheduled(cron = "0 0 0/1 * * ? ")
  public void scanTaskLog() {
    try {
      TraceUtils.initTrace();
      //依赖的是其他 master 节点是否还在注册表里，用于接管它们遗留的执行中任务
      if (instanceMonitor.isUnStable(DiscoverService.WINDY_MASTER)) {
        log.info("master instance is not ready, not start resume dispatch log");
        return;
      }

      boolean tryLock = scheduleLock.tryLock(RESUME_DISPATCH_LOG_SCHEDULE);
      if (!tryLock){
        return;
      }

      log.info("start scan log......");
      // 1 扫描任务日志，只获取正在执行中的日志
      List<DispatchLogBO> runningTaskLog = taskLogRepository.getRunningDispatchLog();
      if (CollectionUtils.isEmpty(runningTaskLog)) {
        return;
      }

      // 2 判断扫描到的任务执行的master节点是否还存在，不存在准备进入重选节点流程
      List<DispatchLogBO> needRunList = resolveNoMasterTaskLog(runningTaskLog);

      // 3 如果当前节点重启后由于IP未变化，但是重启节点没有执行任务
      List<DispatchLogBO> localIpNoRun = resolveLocalIpTaskLog(runningTaskLog);
      needRunList.addAll(localIpNoRun);
      List<DispatchLogBO> logs = needRunList.stream().distinct().collect(Collectors.toList());
      log.debug("start run no master task size={}", logs.size());
      // 4 筛选出来的任务开始切换到当前节点执行
      logs.forEach(dispatcher::resumeTask);
    }catch (Exception e){
      log.info("handle dispatch log error", e);
    }finally {
      TraceUtils.removeTrace();
    }
  }

  private List<DispatchLogBO> resolveLocalIpTaskLog(List<DispatchLogBO> runningTaskLog) {
    String localIP = IpUtils.getLocalIP();
    return runningTaskLog.stream().filter(log -> Objects.equals(localIP, log.getNodeIp()))
        .filter(log -> (System.currentTimeMillis() - log.getUpdateTime()) > MAX_REDO_TIMEOUT)
        .filter(log -> !dispatcher.isExitInJvm(log)).collect(Collectors.toList());
  }


  @Scheduled(cron = "0 0 0 * * ?")
  public void deleteOldLog() {
    List<String> logIds = taskLogRepository.delete7DayLog();
    if (CollectionUtils.isEmpty(logIds)) {
      return;
    }

    boolean batchDeleteSubLogs = subDispatchLogRepository.batchDeleteByLogIds(logIds);
    log.info("batch delete sub logs result={}", batchDeleteSubLogs);
  }

  /**
   * 任务的NodeIP在现有Master的list中不存在时，证明当前任务未执行
   * */
  private List<DispatchLogBO> resolveNoMasterTaskLog(List<DispatchLogBO> runningTaskLog) {
    String localIP = IpUtils.getLocalIP();
    List<String> masterIps = getCurrentMasterIpList();
    return runningTaskLog.stream().filter(log -> !Objects.equals(localIP, log.getNodeIp()))
        .filter(log -> !masterIps.contains(log.getNodeIp())).filter(
            //使用乐观锁，保证当前任务只被一个节点覆盖
            log -> taskLogRepository.updateLogMasterIp(log.getLogId(), localIP,
                log.getLockVersion())).collect(Collectors.toList());
  }

  /**
   * 当前仍存活的 master 节点 IP。
   *
   * <p>直读 Server 端注册表而不是 {@code DiscoveryClient}：后者的数据源是
   * client 侧缓存，默认 30 秒才刷新一次，会把刚下线的节点当成仍存活。</p>
   *
   * <p>自我保护开启时崩溃节点不会被剔除、注册表里会一直留着，
   * 所以再按最后一次心跳时间过滤一遍。</p>
   * */
  private List<String> getCurrentMasterIpList() {
    //注册表按大写 appName 归档，getApplication 不做大小写转换
    Application application = instanceRegistry.getApplication(
        DiscoverService.WINDY_MASTER.toUpperCase(), false);
    if (Objects.isNull(application)) {
      return Collections.emptyList();
    }

    long now = System.currentTimeMillis();
    return application.getInstances().stream()
        .filter(instance -> now - instance.getLeaseInfo().getRenewalTimestamp()
            < LEASE_EXPIRE_MILLIS)
        .map(InstanceInfo::getIPAddr).collect(Collectors.toList());
  }
}
