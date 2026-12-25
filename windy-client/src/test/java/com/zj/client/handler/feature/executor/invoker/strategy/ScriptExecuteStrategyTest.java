package com.zj.client.handler.feature.executor.invoker.strategy;

import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.model.feature.FeatureResponse;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 脚本执行策略的并发回归：Nashorn 的 ScriptEngine 不是线程安全的，
 * 多个用例线程共用一个实例会互相污染 Global 作用域。
 *
 * @author guyuelan
 */
public class ScriptExecuteStrategyTest {

  private static final String SUM_SCRIPT = "return {sum: context.x + 1};";

  @BeforeAll
  public static void checkJavaScriptEngine() {
    ScriptEngine engine = new ScriptEngineManager().getEngineByName("JavaScript");
    //JDK 15 之后移除了 Nashorn，没有引擎时跳过而不是把构建打红
    Assumptions.assumeTrue(Objects.nonNull(engine), "当前 JDK 没有内置 JavaScript 引擎，跳过脚本执行验证");
  }

  @Test
  public void scriptResultShouldBeBoundToContext() {
    ScriptExecuteStrategy strategy = newStrategy();
    FeatureExecuteContext context = new FeatureExecuteContext();
    context.set("x", 1);

    FeatureResponse response = strategy.execute(point(SUM_SCRIPT), context).get(0);

    assertNotNull(response.getExecuteDetailVo());
    assertNotNull(response.getStartTime(), "脚本组件应记录开始执行时间");
    assertTrue(Boolean.TRUE.equals(response.getExecuteDetailVo().responseStatus()),
        "脚本应执行成功，错误=" + response.getExecuteDetailVo().getResponseDetailVo().getErrorMessage());
    assertEquals(2, ((Number) context.get("sum")).intValue());
  }

  @Test
  public void emptyScriptShouldFailWithoutInvokingEngine() {
    ScriptExecuteStrategy strategy = newStrategy();
    FeatureExecuteContext context = new FeatureExecuteContext();

    FeatureResponse response = strategy.execute(point("  "), context).get(0);

    assertEquals(Boolean.FALSE, response.getExecuteDetailVo().responseStatus());
  }

  @Test
  public void eachThreadShouldHoldItsOwnEngine() throws Exception {
    ScriptExecuteStrategy strategy = newStrategy();
    ThreadLocal<?> holder = engineHolderOf(strategy);

    Object currentEngine = holder.get();
    assertNotNull(currentEngine, "当前线程必须能拿到 JavaScript 引擎");

    AtomicReference<Object> otherEngine = new AtomicReference<>();
    Thread thread = new Thread(() -> otherEngine.set(holder.get()), "script-engine-test");
    thread.start();
    thread.join(TimeUnit.SECONDS.toMillis(10));

    assertNotNull(otherEngine.get(), "其他线程必须能拿到 JavaScript 引擎");
    assertNotSame(currentEngine, otherEngine.get(), "不同线程必须持有独立的 ScriptEngine 实例");
  }

  @Test
  public void concurrentScriptsShouldNotPolluteEachOther() throws Exception {
    ScriptExecuteStrategy strategy = newStrategy();
    int threads = 8;
    int rounds = 20;
    ExecutorService pool = Executors.newFixedThreadPool(threads);
    try {
      List<Future<Boolean>> futures = new ArrayList<>();
      for (int t = 0; t < threads; t++) {
        int base = t * 1000;
        futures.add(pool.submit(() -> {
          for (int i = 0; i < rounds; i++) {
            int value = base + i;
            FeatureExecuteContext context = new FeatureExecuteContext();
            context.set("x", value);
            FeatureResponse response = strategy.execute(point(SUM_SCRIPT), context).get(0);
            if (!Boolean.TRUE.equals(response.getExecuteDetailVo().responseStatus())) {
              return false;
            }
            Object sum = context.get("sum");
            if (!(sum instanceof Number) || ((Number) sum).intValue() != value + 1) {
              return false;
            }
          }
          return true;
        }));
      }

      for (Future<Boolean> future : futures) {
        assertTrue(future.get(TimeUnit.MINUTES.toSeconds(2), TimeUnit.SECONDS),
            "并发执行脚本时结果被其他线程污染");
      }
    } finally {
      pool.shutdownNow();
    }
  }

  private static ScriptExecuteStrategy newStrategy() {
    return new ScriptExecuteStrategy(null, Collections.emptyList(), null);
  }

  private static ExecutePointVo point(String script) {
    ExecutorUnit executorUnit = new ExecutorUnit();
    executorUnit.setName("script-point");
    executorUnit.setService(script);
    ExecutePointVo point = new ExecutePointVo();
    point.setPointId("point-1");
    point.setExecutorUnit(executorUnit);
    return point;
  }

  private static ThreadLocal<?> engineHolderOf(ScriptExecuteStrategy strategy) throws Exception {
    Field field = ScriptExecuteStrategy.class.getDeclaredField("engineHolder");
    field.setAccessible(true);
    return (ThreadLocal<?>) field.get(strategy);
  }
}
