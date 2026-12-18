package com.zj.common.digest;

import java.util.concurrent.ThreadLocalRandom;

/**
 * 采样策略：failure/reject 强制 1.0；success 按事件配置与全局默认采样率取较小值。
 *
 * @author guyuelan
 */
public final class SamplePolicy {

  private SamplePolicy() {
  }

  public static double sanitizeRate(double rate) {
    if (Double.isNaN(rate) || rate <= 0D) {
      return 1.0D;
    }
    return Math.min(rate, 1.0D);
  }

  public static double resolveRate(Outcome outcome, double eventRate) {
    if (outcome != null && outcome != Outcome.SUCCESS) {
      return 1.0D;
    }
    double event = sanitizeRate(eventRate);
    double global = sanitizeRate(DigestSettings.getDefaultSampleRate());
    return Math.min(event, global);
  }

  public static boolean shouldEmit(Outcome outcome, double effectiveRate) {
    if (outcome != null && outcome != Outcome.SUCCESS) {
      return true;
    }
    if (effectiveRate >= 1.0D) {
      return true;
    }
    return ThreadLocalRandom.current().nextDouble() < effectiveRate;
  }
}
