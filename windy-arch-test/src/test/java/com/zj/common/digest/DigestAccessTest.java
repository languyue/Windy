package com.zj.common.digest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.utils.TraceUtils;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * 摘要日志核心运行时守卫：生命周期/嵌套复用/异常映射/动态指标/采样/JSON 渲染/异步传播。
 *
 * @author guyuelan
 */
public class DigestAccessTest {

  @AfterEach
  void tearDown() {
    DigestContextHolder.clear();
    TraceUtils.removeTrace();
    DigestSettings.reset();
    DigestErrors.clear();
  }

  @Test
  void executeShouldEmitOnceAndCollectMetrics() {
    AtomicReference<DigestContext> holder = new AtomicReference<>();
    String result = DigestAccess.execute(AccessSpec.of(Module.WORKITEM, "workitem.demand.create"),
        context -> {
          holder.set(context);
          DigestMetrics.increment("retry_count");
          DigestMetrics.increment("retry_count");
          DigestMetrics.set("node_count", 3);
          DigestMetrics.set("lock_acquired", true);
          DigestMetrics.increment("BadKey");
          DigestMetrics.increment("nan_metric", Double.NaN);
          return "ok";
        });
    assertEquals("ok", result);
    DigestContext context = holder.get();
    assertNotNull(context);
    assertEquals(Outcome.SUCCESS, context.getOutcome());
    assertTrue(context.isEmitted());
    assertNull(DigestContextHolder.current());
    assertEquals(Double.valueOf(2.0D), context.getMetrics().get("retry_count"));
    assertEquals(Double.valueOf(3.0D), context.getMetrics().get("node_count"));
    assertEquals(Double.valueOf(1.0D), context.getMetrics().get("lock_acquired"));
    assertFalse(context.getMetrics().containsKey("BadKey"));
    assertFalse(context.getMetrics().containsKey("nan_metric"));
  }

  @Test
  void nestedOpenShouldReuseRootContextAndEmitOnlyWhenRootCloses() {
    DigestContext root = DigestAccess.open(AccessSpec.of(Module.PIPELINE, "pipeline.execute.trigger"));
    DigestContext nested = DigestAccess.open(AccessSpec.of(Module.PIPELINE, "pipeline.execute.start"));
    assertSame(root, nested);
    DigestAccess.close(nested);
    assertFalse(root.isEmitted());
    assertSame(root, DigestContextHolder.current());
    DigestAccess.close(root);
    assertTrue(root.isEmitted());
    assertNull(DigestContextHolder.current());
  }

  @Test
  void nestedExecuteShouldNotEmitInner() {
    AtomicReference<DigestContext> rootHolder = new AtomicReference<>();
    DigestAccess.execute(AccessSpec.of(Module.PIPELINE, "pipeline.execute.trigger"), () -> {
      DigestContext root = DigestContextHolder.current();
      rootHolder.set(root);
      DigestAccess.execute(AccessSpec.of(Module.PIPELINE, "pipeline.execute.start"), () -> {
        DigestMetrics.set("inner_metric", 1);
      });
      assertFalse(root.isEmitted());
      assertSame(root, DigestContextHolder.current());
    });
    assertTrue(rootHolder.get().isEmitted());
    assertEquals(Double.valueOf(1.0D), rootHolder.get().getMetrics().get("inner_metric"));
    assertNull(DigestContextHolder.current());
  }

  @Test
  void executeShouldRecordFallbackFailureAndRethrow() {
    AtomicReference<DigestContext> holder = new AtomicReference<>();
    IllegalStateException error = assertThrows(IllegalStateException.class, () ->
        DigestAccess.execute(AccessSpec.of(Module.WORKITEM, "unregistered.event"), context -> {
          holder.set(context);
          throw new IllegalStateException("boom");
        }));
    assertEquals("boom", error.getMessage());
    DigestContext context = holder.get();
    assertEquals(Outcome.FAILURE, context.getOutcome());
    assertEquals(DigestSettings.getFallbackFailureCode(), context.getErrorCode());
    assertEquals("boom", context.getErrorMsg());
    assertTrue(context.isEmitted());
    assertNull(DigestContextHolder.current());
  }

  @Test
  void registeredMapperShouldDecideRejectOrFailure() {
    DigestErrors.register(throwable -> throwable instanceof IllegalArgumentException
        ? new DigestFailure("Workitem.100001", throwable.getMessage(), Outcome.REJECT) : null);
    AtomicReference<DigestContext> rejectHolder = new AtomicReference<>();
    assertThrows(IllegalArgumentException.class, () ->
        DigestAccess.execute(AccessSpec.of(Module.WORKITEM, "workitem.demand.create"), context -> {
          rejectHolder.set(context);
          throw new IllegalArgumentException("title is blank");
        }));
    assertEquals(Outcome.REJECT, rejectHolder.get().getOutcome());
    assertEquals("Workitem.100001", rejectHolder.get().getErrorCode());
    assertEquals("title is blank", rejectHolder.get().getErrorMsg());

    AtomicReference<DigestContext> failureHolder = new AtomicReference<>();
    assertThrows(UnsupportedOperationException.class, () ->
        DigestAccess.execute(AccessSpec.of(Module.WORKITEM, "workitem.demand.create"), context -> {
          failureHolder.set(context);
          throw new UnsupportedOperationException();
        }));
    assertEquals(Outcome.FAILURE, failureHolder.get().getOutcome());
    assertEquals(DigestSettings.getFallbackFailureCode(), failureHolder.get().getErrorCode());
    assertEquals("UnsupportedOperationException", failureHolder.get().getErrorMsg());
  }

  @Test
  void failureOutcomeShouldNotBeDowngradedByReject() {
    DigestContext context = DigestAccess.open(AccessSpec.of(Module.PIPELINE, "pipeline.node.start"));
    context.reject("Pipeline.1", "reject");
    assertEquals(Outcome.REJECT, context.getOutcome());
    context.fail("Pipeline.2", "fail");
    assertEquals(Outcome.FAILURE, context.getOutcome());
    context.reject("Pipeline.3", "late reject");
    assertEquals(Outcome.FAILURE, context.getOutcome());
    assertEquals("Pipeline.2", context.getErrorCode());
    assertEquals("fail", context.getErrorMsg());
    DigestAccess.close(context);
  }

  @Test
  void disabledSettingsShouldMakeOpenReturnNull() {
    DigestSettings.configure(false, "windy", "test", 1.0D, 20, 20, null, null, null);
    assertNull(DigestAccess.open(AccessSpec.of(Module.SYSTEM, "system.schedule.trigger")));
    assertNull(DigestContextHolder.current());
    DigestMetrics.increment("ignored");
  }

  @Test
  void metricsAndAttrsShouldRespectConfiguredLimits() {
    DigestSettings.configure(true, "windy", "dev", 1.0D, 2, 2,
        DigestSettings.DEFAULT_FALLBACK_FAILURE_CODE,
        DigestSettings.DEFAULT_FALLBACK_REJECT_CODE, null);
    DigestContext context = DigestAccess.open(AccessSpec.of(Module.SYSTEM, "system.notify.send"));
    context.setMetric("metric_one", 1);
    context.setMetric("metric_two", 2);
    context.setMetric("metric_three", 3);
    context.incrementMetric("metric_one", 5);
    context.attr("attr_one", "a");
    context.attr("attr_two", "b");
    context.attr("attr_three", "c");
    context.attr("attr_two", "updated");
    assertEquals(2, context.getMetrics().size());
    assertEquals(Double.valueOf(6.0D), context.getMetrics().get("metric_one"));
    assertFalse(context.getMetrics().containsKey("metric_three"));
    assertEquals(2, context.getAttrs().size());
    assertEquals("updated", context.getAttrs().get("attr_two"));
    assertFalse(context.getAttrs().containsKey("attr_three"));
    DigestAccess.close(context);
  }

  @Test
  void renderShouldProduceStructuredJsonWithEscapingAndOrdering() {
    DigestContext context = DigestAccess.open(AccessSpec.of(Module.WORKITEM, "workitem.demand.create")
        .actor("user-1", "张三")
        .bizKey("demandId:100")
        .subject("demand", "100", "登录优化")
        .traceId("trace-abc")
        .spanId("span-1"));
    context.attr("title", "a\"b\\c\nline");
    context.attr("attempt", 2);
    context.attr("valid", true);
    context.setMetric("node_count", 3);
    context.setMetric("cost_ms", 1.5D);
    String json = DigestLogger.render(context, Instant.parse("2026-01-02T03:04:05.000Z"), 1.0D);
    DigestAccess.close(context);

    assertTrue(json.startsWith("{\"timestamp\":\"2026-01-02T03:04:05.000Z\",\"level\":\"INFO\",\"app\":\"windy\""));
    assertTrue(json.contains("\"env\":\"dev\""));
    assertTrue(json.contains("\"module\":\"workitem\""));
    assertTrue(json.contains("\"event\":\"workitem.demand.create\""));
    assertTrue(json.contains("\"outcome\":\"success\""));
    assertTrue(json.contains("\"error_code\":\"\""));
    assertTrue(json.contains("\"message\":\"需求创建\""));
    assertTrue(json.contains("\"trace_id\":\"trace-abc\""));
    assertTrue(json.contains("\"span_id\":\"span-1\""));
    assertTrue(json.contains("\"biz_key\":\"demandId:100\""));
    assertTrue(json.contains("\"actor_id\":\"user-1\""));
    assertTrue(json.contains("\"actor_name\":\"张三\""));
    assertTrue(json.contains("\"subject_type\":\"demand\""));
    assertTrue(json.contains("\"subject_id\":\"100\""));
    assertTrue(json.contains("\"subject_name\":\"登录优化\""));
    assertTrue(json.contains("\"error_msg\":\"\""));
    assertTrue(json.contains("\"sample_rate\":1"));
    assertTrue(json.contains("\"attrs\":{\"attempt\":2,\"title\":\"a\\\"b\\\\c\\nline\",\"valid\":true}"));
    assertTrue(json.contains("\"metrics\":{\"cost_ms\":1.5,\"node_count\":3}"));
    assertTrue(json.contains("\"duration_ms\":"));
    assertFalse(json.contains("\n"));
    assertFalse(json.contains("\r"));
  }

  @Test
  void renderShouldUseFailureLevelFallbackCodeAndMessageTemplate() {
    DigestContext context = DigestAccess.open(AccessSpec.of(Module.WORKITEM, "workitem.demand.create"));
    context.fail(null, "disk full");
    String json = DigestLogger.render(context, Instant.parse("2026-01-02T03:04:05.000Z"), 1.0D);
    DigestAccess.close(context);
    assertTrue(json.contains("\"level\":\"ERROR\""));
    assertTrue(json.contains("\"outcome\":\"failure\""));
    assertTrue(json.contains("\"error_code\":\"Common.000001\""));
    assertTrue(json.contains("\"message\":\"需求创建失败：disk full\""));
    assertTrue(json.contains("\"error_msg\":\"disk full\""));
  }

  @Test
  void customMessageShouldOverrideDictionary() {
    DigestContext context = DigestAccess.open(AccessSpec.of(Module.AUTH, "auth.login")
        .message("LDAP 登录"));
    String json = DigestLogger.render(context, Instant.parse("2026-01-02T03:04:05.000Z"), 1.0D);
    DigestAccess.close(context);
    assertTrue(json.contains("\"message\":\"LDAP 登录\""));
  }

  @Test
  void samplePolicyShouldForceFullSamplingOnFailureAndTakeMinRateOnSuccess() {
    assertEquals(1.0D, SamplePolicy.sanitizeRate(Double.NaN));
    assertEquals(1.0D, SamplePolicy.sanitizeRate(-0.5D));
    assertEquals(1.0D, SamplePolicy.sanitizeRate(2.0D));
    assertEquals(0.2D, SamplePolicy.sanitizeRate(0.2D));
    assertEquals(1.0D, SamplePolicy.resolveRate(Outcome.FAILURE, 0.01D));
    assertEquals(1.0D, SamplePolicy.resolveRate(Outcome.REJECT, 0.01D));
    DigestSettings.configure(true, "windy", "dev", 0.5D, 20, 20, null, null, null);
    assertEquals(0.5D, SamplePolicy.resolveRate(Outcome.SUCCESS, 1.0D));
    assertEquals(0.1D, SamplePolicy.resolveRate(Outcome.SUCCESS, 0.1D));
    assertTrue(SamplePolicy.shouldEmit(Outcome.FAILURE, 0.0D));
    assertTrue(SamplePolicy.shouldEmit(Outcome.SUCCESS, 1.0D));
  }

  @Test
  void wrappedTaskShouldPropagateAndRestoreContext() throws Exception {
    DigestContext root = new DigestContext(AccessSpec.of(Module.PIPELINE, "pipeline.execute.start"));
    DigestContext other = new DigestContext(AccessSpec.of(Module.SYSTEM, "system.notify.send"));
    DigestContextHolder.bind(root);
    AtomicReference<DigestContext> insideSeen = new AtomicReference<>();
    AtomicReference<DigestContext> afterSeen = new AtomicReference<>();
    Runnable wrapped = DigestExecutors.wrap(() -> {
      insideSeen.set(DigestContextHolder.current());
      DigestMetrics.increment("async_ops");
    });
    Thread worker = new Thread(() -> {
      DigestContextHolder.bind(other);
      try {
        wrapped.run();
        afterSeen.set(DigestContextHolder.current());
      } finally {
        DigestContextHolder.clear();
      }
    });
    worker.start();
    worker.join(5000L);
    DigestAccess.close(root);
    assertSame(root, insideSeen.get());
    assertSame(other, afterSeen.get());
    assertEquals(Double.valueOf(1.0D), root.getMetrics().get("async_ops"));
    assertTrue(other.getMetrics().isEmpty());
    assertNull(DigestContextHolder.current());
  }
}
