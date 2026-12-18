package com.zj.client.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

/**
 * 记录正在执行的构建进程，支持按流水线或按节点记录取消构建。
 *
 * <p>构建进程由 maven 子进程跑起来后，取消轮询只是不再查状态，
 * 真正释放 CPU/内存需要把子进程进程树杀掉，否则后台会堆积大量僵尸构建</p>
 */
@Slf4j
@Component
public class BuildProcessRegistry {

  private static final long DESTROY_GRACE_MILLIS = 500L;

  private final Map<String, BuildProcess> recordProcesses = new ConcurrentHashMap<>();

  public BuildProcess register(String recordId, String historyId) {
    BuildProcess buildProcess = new BuildProcess(recordId, historyId);
    BuildProcess old = recordProcesses.put(recordId, buildProcess);
    if (Objects.nonNull(old)) {
      old.cancel();
    }
    return buildProcess;
  }

  public void unregister(String recordId, BuildProcess buildProcess) {
    if (Objects.isNull(recordId) || Objects.isNull(buildProcess)) {
      return;
    }
    recordProcesses.remove(recordId, buildProcess);
  }

  public void cancelRecord(String recordId) {
    BuildProcess buildProcess = recordProcesses.get(recordId);
    if (Objects.nonNull(buildProcess)) {
      buildProcess.cancel();
      log.info("cancel build process recordId={}", recordId);
    }
  }

  public int cancelPipeline(String historyId) {
    int cancelled = 0;
    for (BuildProcess buildProcess : recordProcesses.values()) {
      if (Objects.equals(historyId, buildProcess.getHistoryId())) {
        buildProcess.cancel();
        cancelled++;
      }
    }
    if (cancelled > 0) {
      log.info("cancel build processes historyId={} count={}", historyId, cancelled);
    }
    return cancelled;
  }

  /**
   * 杀掉进程及其子进程。Java 8 没有 ProcessHandle API，运行期通过反射兼容
   */
  public static void destroyProcessTree(Process process) {
    if (Objects.isNull(process)) {
      return;
    }
    destroyDescendants(process);
    try {
      process.destroy();
    } catch (Throwable e) {
      log.debug("destroy process error", e);
    }
    try {
      if (!process.waitFor(DESTROY_GRACE_MILLIS, TimeUnit.MILLISECONDS)) {
        destroyDescendants(process);
        process.destroyForcibly();
        process.waitFor(DESTROY_GRACE_MILLIS, TimeUnit.MILLISECONDS);
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      process.destroyForcibly();
    } catch (Throwable e) {
      log.debug("destroy process forcibly error", e);
    }
  }

  private static void destroyDescendants(Process process) {
    try {
      Method descendantsMethod = Process.class.getMethod("descendants");
      Object descendants = descendantsMethod.invoke(process);
      if (!(descendants instanceof Stream)) {
        return;
      }
      Class<?> handleClass = Class.forName("java.lang.ProcessHandle");
      Method destroyForciblyMethod = handleClass.getMethod("destroyForcibly");
      ((Stream<?>) descendants).forEach(handle -> {
        try {
          destroyForciblyMethod.invoke(handle);
        } catch (Exception e) {
          log.debug("destroy descendant process error", e);
        }
      });
    } catch (Throwable e) {
      // Java 8 环境没有 ProcessHandle，只能依赖主进程的 destroyForcibly
      log.debug("destroy process descendants not supported", e);
    }
  }

  public static class BuildProcess {
    private final String recordId;
    private final String historyId;
    private final AtomicBoolean cancelled = new AtomicBoolean(false);
    private volatile Process process;

    public BuildProcess(String recordId, String historyId) {
      this.recordId = recordId;
      this.historyId = historyId;
    }

    public String getRecordId() {
      return recordId;
    }

    public String getHistoryId() {
      return historyId;
    }

    public boolean isCancelled() {
      return cancelled.get();
    }

    public void cancel() {
      if (cancelled.compareAndSet(false, true)) {
        Process current = process;
        if (Objects.nonNull(current)) {
          destroyProcessTree(current);
        }
      }
    }

    public void attach(Process process) {
      this.process = process;
      if (cancelled.get()) {
        destroyProcessTree(process);
      }
    }

    public void detach(Process process) {
      if (this.process == process) {
        this.process = null;
      }
    }
  }
}
