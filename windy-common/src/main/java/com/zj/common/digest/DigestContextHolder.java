package com.zj.common.digest;

import java.util.concurrent.Callable;

/**
 * 摘要上下文 ThreadLocal 绑定；嵌套入口复用当前上下文，异步子线程通过 swap/restore 共享同一上下文。
 *
 * @author guyuelan
 */
public final class DigestContextHolder {

  private static final ThreadLocal<DigestContext> CURRENT = new ThreadLocal<>();

  private DigestContextHolder() {
  }

  public static DigestContext current() {
    return CURRENT.get();
  }

  public static void bind(DigestContext context) {
    if (context == null) {
      CURRENT.remove();
    } else {
      CURRENT.set(context);
    }
  }

  public static void clear() {
    CURRENT.remove();
  }

  /**
   * 绑定新上下文并返回当前线程原上下文，供任务结束后 restore。
   */
  public static DigestContext swap(DigestContext context) {
    DigestContext previous = CURRENT.get();
    bind(context);
    return previous;
  }

  public static void restore(DigestContext previous) {
    bind(previous);
  }

  public static void propagate(DigestContext context, Runnable task) {
    DigestContext previous = swap(context);
    try {
      task.run();
    } finally {
      restore(previous);
    }
  }

  public static <T> T propagate(DigestContext context, Callable<T> task) throws Exception {
    DigestContext previous = swap(context);
    try {
      return task.call();
    } finally {
      restore(previous);
    }
  }
}
