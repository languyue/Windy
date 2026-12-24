package com.zj.client.handler.notify;

import com.zj.remote.discover.InstanceMonitor;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.rpc.IMasterCallback;
import com.zj.remote.discover.DiscoverService;
import lombok.extern.slf4j.Slf4j;
import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestMetrics;
import com.zj.common.digest.Module;
import com.zj.common.utils.TraceUtils;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/16
 */
@Slf4j
@Component
public class ClientEventProcessor implements ITaskExecutionNotify, InitializingBean, DisposableBean,
    Runnable {

  /**
   * 单批最多发送的事件数。分批取而不是一次取空，
   * 是为了让剩余事件留在队列里被后续更新覆盖，避免把马上要过期的事件也发出去
   * */
  private static final int DISPATCH_BATCH_SIZE = 20;

  /**
   * 队列空闲时的等待间隔，同时也是同一记录多次变化的合并窗口
   * */
  private static final long IDLE_WAIT_MILLIS = 200L;

  private final InstanceMonitor instanceMonitor;
  private final OptimizePersistLocal optimizePersistLocal;
  private final IMasterCallback masterInvoker;
  private final Executor notifyPersistPool;

  private final NotifyEventHub notifyEventHub = new NotifyEventHub();

  /**
   * 合并重复投递：重试任务串行执行，上一轮没结束时再投递没有意义
   */
  private final AtomicBoolean retrying = new AtomicBoolean(false);

  private volatile boolean running = true;
  private volatile Thread dispatchThread;

  public ClientEventProcessor(InstanceMonitor instanceMonitor,
                              OptimizePersistLocal optimizePersistLocal,
                              IMasterCallback masterInvoker,
                              @Qualifier("notifyPersistPool") Executor notifyPersistPool) {
    this.instanceMonitor = instanceMonitor;
    this.optimizePersistLocal = optimizePersistLocal;
    this.masterInvoker = masterInvoker;
    this.notifyPersistPool = notifyPersistPool;
  }

  @Override
  public void afterPropertiesSet() {
    Thread thread = new Thread(this, "notify-dispatch-thread");
    thread.setDaemon(true);
    thread.start();
    this.dispatchThread = thread;
    log.info("notify dispatch thread started");
  }

  @Override
  public void submit(TaskExecutionNotifyEvent resultEvent) {
    if (Objects.nonNull(resultEvent) && StringUtils.isBlank(resultEvent.getTraceId())) {
      //事件在独立消费线程发送，快照发起线程的 traceId 随事件带过去
      resultEvent.setTraceId(TraceUtils.getTraceId());
    }
    notifyEventHub.submit(resultEvent);
  }

  /**
   * 消费者：按批取出待发事件逐条发送。
   * 单线程串行发送保证同一记录的 CREATE 先于 UPDATE 到达 master
   * */
  @Override
  public void run() {
    while (running) {
      try {
        if (!notifyEventHub.awaitEvent(IDLE_WAIT_MILLIS)) {
          continue;
        }
        notifyEventHub.drainBatch(DISPATCH_BATCH_SIZE).forEach(this::sendDirectly);
      } catch (Exception e) {
        log.error("dispatch notify event error", e);
      }
    }
  }

  @Override
  public void destroy() {
    running = false;
    Thread thread = dispatchThread;
    if (Objects.nonNull(thread)) {
      thread.interrupt();
    }

    //停机前把队列里剩下的通知尽量发出去，发不出去的会进入本地缓存
    int remaining = notifyEventHub.size();
    if (remaining > 0) {
      log.info("notify dispatch is stopping, flush {} pending events", remaining);
      notifyEventHub.drainAll().forEach(this::sendDirectly);
    }
  }

  /**
   * 直接发送一次通知。发送失败（含 master 返回 data=false、不可达、异常）一律交给本地缓存，
   * 由定时任务重试；只在异常时落盘会让终态通知在 master 抖动时永久丢失
   * */
  private boolean sendDirectly(TaskExecutionNotifyEvent resultEvent) {
    log.info("send notify event type={} executeId={}", resultEvent.getNotifyType(),
        resultEvent.getExecuteId());
    //消费线程没有业务上下文，从事件恢复发起时的 traceId，发完即清
    if (StringUtils.isNotBlank(resultEvent.getTraceId())) {
      TraceUtils.putTrace(resultEvent.getTraceId());
    }
    try {
      String notifyType = resultEvent.getNotifyType() == null
          ? "" : resultEvent.getNotifyType().name();
      AccessSpec spec = AccessSpec.of(Module.SYSTEM, "system.notify.send")
          .bizKey("executeId:" + resultEvent.getExecuteId())
          .subject("task_execution_event", resultEvent.getExecuteId(), notifyType);
      boolean success = DigestAccess.execute(spec, context -> {
        if (Objects.nonNull(context)) {
          context.attr("notify_type", notifyType);
        }
        boolean notifySuccess = masterInvoker.notifyExecuteEvent(resultEvent);
        DigestMetrics.set("notify_success", notifySuccess ? 1.0D : 0.0D);
        return notifySuccess;
      });
      if (!success) {
        optimizePersistLocal.persistNotify(resultEvent);
      }
      return success;
    } catch (Exception e) {
      log.error("notify event error save to file", e);
      optimizePersistLocal.persistNotify(resultEvent);
      return false;
    } finally {
      TraceUtils.removeTrace();
    }
  }

  /**
   * 启动完成后把恢复出来的事件立即发一轮，不必等 10 秒定时器。
   *
   * <p>这条路径不经过 {@link InstanceMonitor} 的启动稳定窗口：事件是从
   * 本地镜像文件里读出来的历史积压，发送失败只会重新入队，不丢数据。</p>
   * */
  @EventListener(ApplicationReadyEvent.class)
  public void retryRestoredEvents() {
    triggerRetry("restore");
  }

  /**
   * 定时将未通知成功的状态同步到master。
   *
   * <p>调度线程只负责按节奏投递，逐条重试交给 notifyPersistPool 串行执行：
   * 单条通知要等一次 HTTP 超时（OkHttp 60s + RestTemplate 10s，最坏 70s），
   * 跑在调度线程里会把每 5 秒一次的插件同步一起堵死。
   * 待重试事件由 {@link OptimizePersistLocal} 统一维护在内存队列里，
   * 每轮全量重试，因此合并掉多余的投递不影响最终一致性。</p>
   */
  @Scheduled(cron = "0/10 * * * * ? ")
  public void asyncNotifyPersist() {
    //注册表里还没有 master 实例时不能发，否则必然失败并占住重试线程
    if (instanceMonitor.isUnStable(DiscoverService.WINDY_MASTER)) {
      return;
    }
    triggerRetry("schedule");
  }

  private void triggerRetry(String source) {
    if (!retrying.compareAndSet(false, true)) {
      log.info("notify persist retry is running, merge this {} request", source);
      return;
    }

    try {
      notifyPersistPool.execute(() -> {
        try {
          handleNotifyFromCache();
        } catch (Exception e) {
          log.error("retry persist notify error", e);
        } finally {
          //释放标志必须落在任务末尾，否则异常或提交失败会让后续重试被永久挡住
          retrying.set(false);
        }
      });
    } catch (Exception e) {
      retrying.set(false);
      log.error("submit notify persist task error", e);
    }
  }

  private void handleNotifyFromCache() {
    List<TaskExecutionNotifyEvent> resultEvents = optimizePersistLocal.getCacheList();
    if (CollectionUtils.isEmpty(resultEvents)) {
      return;
    }

    List<TaskExecutionNotifyEvent> handledEvents = resultEvents.stream().filter(this::sendDirectly)
        .collect(Collectors.toList());
    optimizePersistLocal.removeCache(handledEvents);
  }
}
