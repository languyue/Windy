package com.zj.arch;

import com.zj.common.concurrent.WindyThreadPool;
import com.zj.common.concurrent.WrapperRunnable;
import com.zj.common.utils.TraceUtils;
import org.junit.jupiter.api.Test;
import org.springframework.util.concurrent.ListenableFuture;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 线程池上下文传播守卫：并发提交不能串 traceId、空快照必须覆盖残留上下文、
 * Callable 异常不能被包装器吞掉、submitListenable 同样携带上下文。
 *
 * @author guyuelan
 */
public class WindyThreadPoolTraceTest {

  private WindyThreadPool newPool(int core, int max, int queueSize) {
    WindyThreadPool pool = new WindyThreadPool();
    pool.setCorePoolSize(core);
    pool.setMaxPoolSize(max);
    pool.setQueueSize(queueSize);
    pool.setThreadNamePrefix("trace-test-");
    pool.afterPropertiesSet();
    return pool;
  }

  @Test
  void concurrentSubmitsShouldNotLeakTraceAcrossThreads() throws Exception {
    WindyThreadPool pool = newPool(2, 2, 1000);
    try {
      int submitterCount = 8;
      int tasksPerSubmitter = 100;
      CountDownLatch start = new CountDownLatch(1);
      CountDownLatch done = new CountDownLatch(submitterCount * tasksPerSubmitter);
      AtomicInteger mismatch = new AtomicInteger();
      List<Thread> submitters = new ArrayList<>();
      for (int i = 0; i < submitterCount; i++) {
        String tid = "trace-" + i;
        Thread submitter = new Thread(() -> {
          try {
            start.await();
            for (int j = 0; j < tasksPerSubmitter; j++) {
              TraceUtils.putTrace(tid);
              pool.execute(() -> {
                try {
                  if (!tid.equals(TraceUtils.getTraceId())) {
                    mismatch.incrementAndGet();
                  }
                } finally {
                  done.countDown();
                }
              });
            }
          } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
          } finally {
            TraceUtils.removeTrace();
          }
        });
        submitters.add(submitter);
        submitter.start();
      }
      start.countDown();
      assertTrue(done.await(30, TimeUnit.SECONDS), "tasks should finish in time");
      assertEquals(0, mismatch.get(), "并发提交的 traceId 不能互相串");
      assertNull(pool.submit(TraceUtils::getTraceId).get(5, TimeUnit.SECONDS),
          "任务结束后池线程必须清空 MDC，不能残留给后续任务");
    } finally {
      pool.shutdown();
    }
  }

  @Test
  void emptySnapshotShouldOverrideStaleContextOnWorkerThread() {
    TraceUtils.removeTrace();
    String[] seen = new String[1];
    Runnable wrapped = WrapperRunnable.wrapper(() -> seen[0] = TraceUtils.getTraceId());
    // 模拟池线程上残留了上一个任务（或未包装任务）留下的上下文
    TraceUtils.putTrace("stale-tid");
    try {
      wrapped.run();
    } finally {
      TraceUtils.removeTrace();
    }
    assertNull(seen[0], "提交线程无上下文时，任务不能继承执行线程上的残留 traceId");
  }

  @Test
  void callableFailureShouldPropagateToFuture() {
    WindyThreadPool pool = newPool(1, 1, 10);
    try {
      Future<String> future = pool.submit(() -> {
        throw new IllegalStateException("boom");
      });
      ExecutionException exception = assertThrows(ExecutionException.class,
          () -> future.get(5, TimeUnit.SECONDS));
      assertTrue(exception.getCause() instanceof IllegalStateException,
          "Callable 异常必须原样传给 Future，不能被包装器吞掉");
    } finally {
      pool.shutdown();
    }
  }

  @Test
  void submitListenableShouldPropagateTraceId() throws Exception {
    WindyThreadPool pool = newPool(1, 1, 10);
    try {
      String[] seen = new String[1];
      TraceUtils.putTrace("listen-tid");
      ListenableFuture<?> future;
      try {
        future = pool.submitListenable(() -> seen[0] = TraceUtils.getTraceId());
      } finally {
        TraceUtils.removeTrace();
      }
      future.get(5, TimeUnit.SECONDS);
      assertEquals("listen-tid", seen[0], "submitListenable 同样需要携带提交线程的 traceId");
    } finally {
      pool.shutdown();
    }
  }

  @Test
  void callerRunsPolicyShouldRestoreSubmitterTrace() throws Exception {
    WindyThreadPool pool = new WindyThreadPool();
    pool.setCorePoolSize(1);
    pool.setMaxPoolSize(1);
    pool.setQueueSize(1);
    pool.setThreadNamePrefix("caller-runs-test-");
    pool.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
    pool.afterPropertiesSet();
    CountDownLatch blocker = new CountDownLatch(1);
    CountDownLatch started = new CountDownLatch(1);
    try {
      pool.execute(() -> {
        started.countDown();
        try {
          blocker.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
      });
      assertTrue(started.await(5, TimeUnit.SECONDS), "blocker task should start");
      pool.execute(() -> {
      }); // 占满唯一的队列位
      TraceUtils.putTrace("caller-tid");
      try {
        pool.execute(() -> {
        }); // 池满被拒绝，CallerRunsPolicy 退回提交线程同步执行
        assertEquals("caller-tid", TraceUtils.getTraceId(),
            "CallerRunsPolicy 在提交线程执行完后必须恢复提交线程自己的 traceId");
      } finally {
        TraceUtils.removeTrace();
      }
    } finally {
      blocker.countDown();
      pool.shutdown();
    }
  }
}
