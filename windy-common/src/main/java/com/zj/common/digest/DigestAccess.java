package com.zj.common.digest;

/**
 * 摘要日志入口模板：open/close 管理 root 生命周期；execute 封装 BizHandler 的统一 try-catch-finally。
 *
 * <ul>
 *   <li>嵌套入口复用当前线程 root 上下文，按 enter/exit 计数，仅 root 结束才发射一次；</li>
 *   <li>close 只标记 outcome 并发射，不吞异常；发射全程 fail-safe；</li>
 *   <li>禁用开关打开时 open 返回 null，所有后续打点自动 no-op。</li>
 * </ul>
 *
 * @author guyuelan
 */
public final class DigestAccess {

  private DigestAccess() {
  }

  /**
   * 开启一次摘要事件；当前线程已有上下文时复用并增加嵌套计数。
   */
  public static DigestContext open(AccessSpec spec) {
    if (spec == null) {
      return null;
    }
    DigestContext current = DigestContextHolder.current();
    if (current != null) {
      current.retain();
      return current;
    }
    if (!DigestSettings.isEnabled()) {
      return null;
    }
    DigestContext context = new DigestContext(spec);
    DigestContextHolder.bind(context);
    return context;
  }

  /**
   * 结束一次摘要事件：仅 root（嵌套计数归零）时 finish + emit + clear。
   */
  public static void close(DigestContext context) {
    if (context == null) {
      return;
    }
    boolean root;
    try {
      root = context.release();
    } catch (Throwable ignored) {
      root = false;
    }
    if (!root) {
      return;
    }
    try {
      DigestLogger.emit(context);
    } finally {
      if (DigestContextHolder.current() == context) {
        DigestContextHolder.clear();
      }
    }
  }

  /**
   * 全局异常处理器桥接：被 @ExceptionHandler 处理的异常不会进入 Interceptor afterCompletion。
   */
  public static void markReject(String errorCode, String errorMsg) {
    DigestContext context = DigestContextHolder.current();
    if (context != null) {
      context.reject(errorCode, errorMsg);
    }
  }

  public static void markFailure(String errorCode, String errorMsg) {
    DigestContext context = DigestContextHolder.current();
    if (context != null) {
      context.fail(errorCode, errorMsg);
    }
  }

  /**
   * 将异常映射后写入指定上下文；若已被异常处理器标记过则保留先前的错误信息。
   */
  public static void recordThrowable(DigestContext context, Throwable throwable) {
    if (context == null || throwable == null) {
      return;
    }
    if (context.getOutcome() != Outcome.SUCCESS) {
      return;
    }
    DigestFailure failure = DigestErrors.map(throwable);
    if (failure.getOutcome() == Outcome.REJECT) {
      context.reject(failure.getCode(), failure.getMessage());
    } else {
      context.fail(failure.getCode(), failure.getMessage());
    }
  }

  @FunctionalInterface
  public interface BizHandler<T> {
    T handle(DigestContext context) throws Exception;
  }

  public static <T> T execute(AccessSpec spec, BizHandler<T> handler) {
    DigestContext context = open(spec);
    try {
      return handler.handle(context);
    } catch (Throwable throwable) {
      recordThrowable(context, throwable);
      rethrow(throwable);
      return null;
    } finally {
      close(context);
    }
  }

  public static void execute(AccessSpec spec, Runnable handler) {
    DigestContext context = open(spec);
    try {
      handler.run();
    } catch (Throwable throwable) {
      recordThrowable(context, throwable);
      rethrow(throwable);
    } finally {
      close(context);
    }
  }

  private static void rethrow(Throwable throwable) {
    if (throwable instanceof RuntimeException) {
      throw (RuntimeException) throwable;
    }
    if (throwable instanceof Error) {
      throw (Error) throwable;
    }
    throw new RuntimeException(throwable);
  }
}
