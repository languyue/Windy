package com.zj.common.concurrent;

import org.slf4j.MDC;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.Callable;

/**
 * @author guyuelan
 * @since 2023/6/27
 */
public class WrapperRunnable {

  /**
   * 包装 Callable 并把提交线程的 MDC 快照带入执行线程。
   * 任务异常必须原样抛给 Future，不能在这里吞掉，否则并发任务失败会完全静默。
   * 每次提交都要现场调用生成新的包装对象，不能缓存复用：快照取自调用时刻。
   */
  public static <V> Callable<V> wrapperCall(Callable<V> callable) {
    Map<String, String> contextMap = MDC.getCopyOfContextMap();
    return () -> {
      Map<String, String> backup = MDC.getCopyOfContextMap();
      try {
        MDC.setContextMap(contextMap != null ? contextMap : Collections.emptyMap());
        return callable.call();
      } finally {
        restore(backup);
      }
    };
  }

  /**
   * 包装 Runnable 并把提交线程的 MDC 快照带入执行线程，任务结束恢复执行前的上下文。
   * 每次提交都要现场调用生成新的包装对象，不能缓存复用：快照取自调用时刻。
   */
  public static Runnable wrapper(Runnable runnable) {
    Map<String, String> contextMap = MDC.getCopyOfContextMap();
    return () -> {
      Map<String, String> backup = MDC.getCopyOfContextMap();
      try {
        // 提交线程没有 MDC（轮询/发送/定时线程）时也必须覆盖执行线程，
        // 否则池线程上残留的上下文会串进本次任务
        MDC.setContextMap(contextMap != null ? contextMap : Collections.emptyMap());
        runnable.run();
      } finally {
        restore(backup);
      }
    };
  }

  /**
   * CRR（capture-replay-restore）的 restore 步骤：恢复进入任务前的线程上下文，而不是简单清空。
   * 正常池线程原本没有上下文（backup 为空）时等价于清空，任务间不会残留；
   * CallerRunsPolicy 退回提交线程执行、或同线程嵌套调用时，backup 是调用方自己的上下文，
   * 恢复它可避免调用方后续日志丢 tid。
   */
  private static void restore(Map<String, String> backup) {
    if (backup != null && !backup.isEmpty()) {
      MDC.setContextMap(backup);
    } else {
      MDC.clear();
    }
  }
}
