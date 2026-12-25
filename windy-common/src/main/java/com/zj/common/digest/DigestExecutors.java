package com.zj.common.digest;

import com.zj.common.concurrent.WrapperRunnable;
import java.util.concurrent.Callable;
import org.springframework.core.task.TaskDecorator;

/**
 * 同事务异步传播：把提交线程的摘要上下文带入执行线程，任务结束恢复原上下文；MDC 传播复用 WrapperRunnable。
 *
 * @author guyuelan
 */
public final class DigestExecutors {

  private DigestExecutors() {
  }

  public static Runnable wrap(Runnable task) {
    if (task == null) {
      return null;
    }
    final DigestContext captured = DigestContextHolder.current();
    Runnable withDigest = () -> {
      DigestContext previous = DigestContextHolder.swap(captured);
      try {
        task.run();
      } finally {
        DigestContextHolder.restore(previous);
      }
    };
    return WrapperRunnable.wrapper(withDigest);
  }

  public static <T> Callable<T> wrap(Callable<T> task) {
    if (task == null) {
      return null;
    }
    final DigestContext captured = DigestContextHolder.current();
    Callable<T> withDigest = () -> {
      DigestContext previous = DigestContextHolder.swap(captured);
      try {
        return task.call();
      } finally {
        DigestContextHolder.restore(previous);
      }
    };
    return WrapperRunnable.wrapperCall(withDigest);
  }

  public static TaskDecorator taskDecorator() {
    return DigestExecutors::wrap;
  }
}
