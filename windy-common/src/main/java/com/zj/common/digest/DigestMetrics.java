package com.zj.common.digest;

/**
 * 业务打点静态门面：任意流程节点动态新增数值指标（increment 累加 / set 覆盖）。
 *
 * <p>无摘要上下文（裸线程/非入口调用）时静默 no-op；key 非法或超上限时静默忽略，绝不影响业务。</p>
 *
 * @author guyuelan
 */
public final class DigestMetrics {

  private DigestMetrics() {
  }

  public static void increment(String key) {
    increment(key, 1.0D);
  }

  public static void increment(String key, double delta) {
    DigestContext context = DigestContextHolder.current();
    if (context == null) {
      return;
    }
    try {
      context.incrementMetric(key, delta);
    } catch (Throwable ignored) {
      // 打点失败不影响业务
    }
  }

  public static void set(String key, double value) {
    DigestContext context = DigestContextHolder.current();
    if (context == null) {
      return;
    }
    try {
      context.setMetric(key, value);
    } catch (Throwable ignored) {
      // 打点失败不影响业务
    }
  }

  public static void set(String key, boolean value) {
    set(key, value ? 1.0D : 0.0D);
  }
}
