package com.zj.master.schedule;

import com.netflix.appinfo.ApplicationInfoManager;
import com.netflix.appinfo.InstanceInfo;
import com.netflix.discovery.shared.Application;
import com.netflix.eureka.registry.PeerAwareInstanceRegistry;
import com.zj.remote.discover.DiscoverService;
import com.zj.remote.discover.InstanceMonitor;
import com.zj.common.utils.IpUtils;
import com.zj.common.utils.TraceUtils;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.master.dispatch.Dispatcher;
import com.zj.master.infrastructure.lock.IScheduleLock;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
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

  /**
   * 启动认领失败（注册表未就绪/锁被占）后的重试间隔
   */
  private static final long STARTUP_RETRY_DELAY_SECONDS = 5;

  private final IDispatchLogCommandRepository taskLogRepository;
  private final ISubDispatchLogCommandRepository subDispatchLogRepository;
  private final PeerAwareInstanceRegistry instanceRegistry;
  private final InstanceMonitor instanceMonitor;
  private final Dispatcher dispatcher;
  private final IScheduleLock scheduleLock;
  private final ApplicationInfoManager applicationInfoManager;
  private final AtomicBoolean startupClaimDone = new AtomicBoolean(false);
  private final ScheduledExecutorService startupClaimExecutor = Executors.newSingleThreadScheduledExecutor(
      runnable -> {
        Thread thread = new Thread(runnable, "dispatch-log-startup-claim");
        thread.setDaemon(true);
        return thread;
      });

  public DispatchLogSchedule(IDispatchLogCommandRepository taskLogRepository,
                             ISubDispatchLogCommandRepository subDispatchLogRepository,
                             PeerAwareInstanceRegistry instanceRegistry, InstanceMonitor instanceMonitor,
                             Dispatcher dispatcher, IScheduleLock scheduleLock,
                             ApplicationInfoManager applicationInfoManager) {
    this.taskLogRepository = taskLogRepository;
    this.subDispatchLogRepository = subDispatchLogRepository;
    this.instanceRegistry = instanceRegistry;
    this.instanceMonitor = instanceMonitor;
    this.dispatcher = dispatcher;
    this.scheduleLock = scheduleLock;
    this.applicationInfoManager = applicationInfoManager;
  }

  /**
   * master 重启后尽快接管本机之前遗留的执行中任务，不用等周期扫描；
   * 周期扫描保留为低频兜底
   * */
  @EventListener(ApplicationReadyEvent.class)
  public void onApplicationReady() {
    startupClaimExecutor.execute(this::runStartupClaim);
  }

  private void runStartupClaim() {
    if (startupClaimDone.get()) {
      return;
    }
    boolean done;
    try {
      done = doScanTaskLog(true);
    } catch (Exception e) {
      log.warn("startup claim dispatch log error, retry later", e);
      done = false;
    }
    if (done) {
      startupClaimDone.set(true);
      log.info("startup claim dispatch log finished, fallback to low frequency schedule");
      startupClaimExecutor.shutdown();
      return;
    }
    try {
      startupClaimExecutor.schedule(this::runStartupClaim, STARTUP_RETRY_DELAY_SECONDS,
          TimeUnit.SECONDS);
    } catch (RejectedExecutionException e) {
      log.info("startup claim executor is closed, skip retry");
    }
  }

  @PreDestroy
  public void destroy() {
    startupClaimExecutor.shutdownNow();
  }

  @Scheduled(cron = "0 0 0/1 * * ? ")
  public void scanTaskLog() {
    try {
      doScanTaskLog(false);
    } catch (Exception e) {
      log.info("handle dispatch log error", e);
    }
  }

  /**
   * 扫描并认领 RUNNING 状态的调度日志
   *
   * @param startup 是否启动认领：本机刚启动，优先接管 node_ip 为本机的任务
   * @return false 表示注册表/锁未就绪，启动认领需要重试；true 表示本轮已完成
   * */
  private boolean doScanTaskLog(boolean startup) {
    TraceUtils.initTrace();
    try {
      //依赖的是其他 master 节点是否还在注册表里，用于接管它们遗留的执行中任务
      if (instanceMonitor.isUnStable(DiscoverService.WINDY_MASTER)) {
        log.info("master instance is not ready, not start resume dispatch log startup={}", startup);
        return false;
      }

      boolean tryLock = scheduleLock.tryLock(RESUME_DISPATCH_LOG_SCHEDULE);
      if (!tryLock) {
        log.debug("dispatch log schedule lock not acquired, skip startup={}", startup);
        return false;
      }

      try {
        log.info("start scan dispatch log startup={}", startup);
        // 1 扫描任务日志，只获取正在执行中的日志
        List<DispatchLogBO> runningTaskLog = taskLogRepository.getRunningDispatchLog();
        if (CollectionUtils.isEmpty(runningTaskLog)) {
          log.debug("no running dispatch log startup={}", startup);
          return true;
        }

        // 2 判断扫描到的任务执行的master节点是否还存在，不存在准备进入重选节点流程
        List<DispatchLogBO> needRunList = resolveNoMasterTaskLog(runningTaskLog);

        // 3 如果当前节点重启后由于IP未变化，但是重启节点没有执行任务
        List<DispatchLogBO> localIpNoRun = resolveLocalIpTaskLog(runningTaskLog, startup);
        needRunList.addAll(localIpNoRun);
        List<DispatchLogBO> logs = needRunList.stream().distinct().collect(Collectors.toList());
        log.info("resume dispatch log size={} startup={}", logs.size(), startup);
        // 4 筛选出来的任务开始切换到当前节点执行
        logs.forEach(dispatcher::resumeTask);
        return true;
      } finally {
        scheduleLock.unlock(RESUME_DISPATCH_LOG_SCHEDULE);
      }
    } finally {
      TraceUtils.removeTrace();
    }
  }

  private List<DispatchLogBO> resolveLocalIpTaskLog(List<DispatchLogBO> runningTaskLog,
      boolean startup) {
    String localIP = IpUtils.getLocalIP();
    //启动认领时本机可能还有其他存活的 master 实例（同机多实例共用 IP），
    //此时不能用启动即认领，保留 1h 的陈旧判断避免抢占另一实例正在执行的任务
    boolean hasOtherLocalMaster = startup && hasOtherLocalIpMaster(localIP);
    if (hasOtherLocalMaster) {
      log.warn("another alive master instance on same ip={}, keep stale check for local dispatch log",
          localIP);
    }
    long now = System.currentTimeMillis();
    return runningTaskLog.stream().filter(log -> Objects.equals(localIP, log.getNodeIp()))
        .filter(log -> !hasOtherLocalMaster || (now - log.getUpdateTime()) > MAX_REDO_TIMEOUT)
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
    if (CollectionUtils.isEmpty(masterIps)) {
      //注册表异常为空时不能把所有 RUNNING 任务都当日志无主批量认领
      log.warn("no alive master instance in registry, skip no-master dispatch log claim");
      return new ArrayList<>();
    }
    return runningTaskLog.stream().filter(log -> !Objects.equals(localIP, log.getNodeIp()))
        .filter(log -> !masterIps.contains(log.getNodeIp())).filter(
            //使用乐观锁，保证当前任务只被一个节点覆盖
            log -> taskLogRepository.updateLogMasterIp(log.getLogId(), localIP,
                log.getLockVersion())).collect(Collectors.toList());
  }

  /**
   * 同机是否还存活其他 master 实例（多实例共用 IP 时靠实例 Id 区分）
   * */
  private boolean hasOtherLocalIpMaster(String localIP) {
    InstanceInfo self = Objects.isNull(applicationInfoManager) ? null
        : applicationInfoManager.getInfo();
    return getCurrentMasterInstanceList().stream()
        .filter(instance -> Objects.equals(localIP, instance.getIPAddr()))
        .anyMatch(instance -> !isSameInstance(instance, self));
  }

  private boolean isSameInstance(InstanceInfo instance, InstanceInfo self) {
    if (Objects.isNull(self)) {
      return false;
    }
    if (StringUtils.isNotBlank(instance.getInstanceId()) && StringUtils.isNotBlank(
        self.getInstanceId())) {
      return Objects.equals(instance.getInstanceId(), self.getInstanceId());
    }
    return Objects.equals(instance.getHostName(), self.getHostName())
        && Objects.equals(instance.getPort(), self.getPort());
  }

  /**
   * 当前仍存活的 master 节点实例。
   *
   * <p>直读 Server 端注册表而不是 {@code DiscoveryClient}：后者的数据源是
   * client 侧缓存，默认 30 秒才刷新一次，会把刚下线的节点当成仍存活。</p>
   *
   * <p>自我保护开启时崩溃节点不会被剔除、注册表里会一直留着，
   * 所以再按最后一次心跳时间过滤一遍。</p>
   * */
  private List<InstanceInfo> getCurrentMasterInstanceList() {
    //注册表按大写 appName 归档，getApplication 不做大小写转换
    Application application = instanceRegistry.getApplication(
        DiscoverService.WINDY_MASTER.toUpperCase(), false);
    if (Objects.isNull(application)) {
      return Collections.emptyList();
    }

    long now = System.currentTimeMillis();
    return application.getInstances().stream()
        .filter(instance -> Objects.nonNull(instance.getLeaseInfo())
            && now - instance.getLeaseInfo().getRenewalTimestamp() < LEASE_EXPIRE_MILLIS)
        .collect(Collectors.toList());
  }

  private List<String> getCurrentMasterIpList() {
    return getCurrentMasterInstanceList().stream().map(InstanceInfo::getIPAddr)
        .collect(Collectors.toList());
  }
}
