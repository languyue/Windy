package com.zj.common.concurrent;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

/**
 * 线程上下文透传测试：提交线程 MDC 快照注入执行线程，任务结束恢复执行前上下文，异常原样抛出。
 *
 * @author guyuelan
 */
public class WrapperRunnableTest {

  @AfterEach
  void tearDown() {
    MDC.clear();
  }

  @Test
  void wrapperShouldPropagateMdcSnapshotToWorker() {
    MDC.put("tid", "trace-1");
    AtomicReference<String> captured = new AtomicReference<>();
    Runnable wrapped = WrapperRunnable.wrapper(() -> captured.set(MDC.get("tid")));

    MDC.clear();
    wrapped.run();

    assertEquals("trace-1", captured.get());
    assertNull(MDC.get("tid"), "执行线程原有上下文为空时结束后应清空");
  }

  @Test
  void wrapperShouldOverrideStaleContextAndRestoreBackup() {
    MDC.put("tid", "submitter");
    AtomicReference<String> captured = new AtomicReference<>();
    Runnable wrapped = WrapperRunnable.wrapper(() -> {
      captured.set(MDC.get("tid"));
      MDC.put("inside", "worker");
    });

    MDC.clear();
    MDC.put("stale", "old");

    wrapped.run();

    assertEquals("submitter", captured.get());
    assertEquals("old", MDC.get("stale"), "任务结束后应恢复执行前的上下文");
    assertNull(MDC.get("tid"));
    assertNull(MDC.get("inside"));
  }

  @Test
  void wrapperShouldClearWorkerContextWhenSubmitterHasNoMdc() {
    MDC.clear();
    AtomicReference<String> hasValue = new AtomicReference<>("unset");
    Map<String, String> captured = new HashMap<>();
    Runnable wrapped = WrapperRunnable.wrapper(() -> {
      hasValue.set(MDC.get("stale"));
      captured.putAll(MDC.getCopyOfContextMap() == null ? new HashMap<>()
          : MDC.getCopyOfContextMap());
    });

    MDC.put("stale", "leak");
    wrapped.run();

    assertNull(hasValue.get());
    assertEquals(0, captured.size());
    assertEquals("leak", MDC.get("stale"), "同线程执行时应恢复调用方自己的上下文");
  }

  @Test
  void wrapperShouldCaptureSnapshotAtSubmissionTime() {
    AtomicReference<String> first = new AtomicReference<>();
    AtomicReference<String> second = new AtomicReference<>();
    MDC.put("tid", "first");
    Runnable firstTask = WrapperRunnable.wrapper(() -> first.set(MDC.get("tid")));
    MDC.put("tid", "second");
    Runnable secondTask = WrapperRunnable.wrapper(() -> second.set(MDC.get("tid")));

    MDC.clear();
    firstTask.run();
    secondTask.run();

    assertEquals("first", first.get());
    assertEquals("second", second.get());
  }

  @Test
  void wrapperCallShouldReturnValueAndRestoreContext() throws Exception {
    MDC.put("tid", "call-trace");
    Callable<String> callable = WrapperRunnable.wrapperCall(() -> "result-" + MDC.get("tid"));

    MDC.clear();

    assertEquals("result-call-trace", callable.call());
    assertNull(MDC.get("tid"));
  }

  @Test
  void wrapperCallShouldRethrowExceptionAndRestoreContext() {
    MDC.put("tid", "error-trace");
    IllegalStateException failure = new IllegalStateException("boom");
    Callable<Void> callable = WrapperRunnable.wrapperCall(() -> {
      throw failure;
    });

    MDC.clear();
    MDC.put("backup", "keep");

    IllegalStateException thrown = assertThrows(IllegalStateException.class, callable::call);

    assertSame(failure, thrown);
    assertEquals("keep", MDC.get("backup"));
    assertNull(MDC.get("tid"));
  }

  @Test
  void wrapperShouldRestoreContextWhenRunnableThrows() {
    MDC.put("tid", "task-trace");
    RuntimeException failure = new RuntimeException("boom");
    Runnable wrapped = WrapperRunnable.wrapper(() -> {
      throw failure;
    });

    MDC.clear();
    MDC.put("backup", "keep");

    RuntimeException thrown = assertThrows(RuntimeException.class, wrapped::run);

    assertSame(failure, thrown);
    assertEquals("keep", MDC.get("backup"));
    assertNull(MDC.get("tid"));
  }
}
