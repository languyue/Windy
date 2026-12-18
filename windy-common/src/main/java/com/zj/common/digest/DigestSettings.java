package com.zj.common.digest;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 摘要日志全局配置，由各进程启动时从 Spring Environment 注入；默认值可直接运行。
 *
 * @author guyuelan
 */
public final class DigestSettings {

  public static final String DEFAULT_FALLBACK_FAILURE_CODE = "Common.000001";
  public static final String DEFAULT_FALLBACK_REJECT_CODE = "Common.000002";

  private static final List<String> DEFAULT_EXCLUDE_PATHS = Collections.unmodifiableList(Arrays.asList(
      "/actuator/**", "/error", "/favicon.ico", "/logo.svg", "/static/**", "/webjars/**"));

  private static volatile boolean enabled = true;
  private static volatile String app = "windy";
  private static volatile String env = "dev";
  private static volatile double defaultSampleRate = 1.0D;
  private static volatile int maxMetricsPerEvent = 20;
  private static volatile int maxAttrsPerEvent = 20;
  private static volatile String fallbackFailureCode = DEFAULT_FALLBACK_FAILURE_CODE;
  private static volatile String fallbackRejectCode = DEFAULT_FALLBACK_REJECT_CODE;
  private static volatile List<String> excludePaths = DEFAULT_EXCLUDE_PATHS;

  private DigestSettings() {
  }

  public static void configure(boolean enabled, String app, String env, double defaultSampleRate,
      int maxMetricsPerEvent, int maxAttrsPerEvent, String fallbackFailureCode,
      String fallbackRejectCode, List<String> excludePaths) {
    DigestSettings.enabled = enabled;
    DigestSettings.app = isBlank(app) ? "windy" : app.trim();
    DigestSettings.env = isBlank(env) ? "dev" : env.trim();
    DigestSettings.defaultSampleRate = SamplePolicy.sanitizeRate(defaultSampleRate);
    DigestSettings.maxMetricsPerEvent = maxMetricsPerEvent > 0 ? maxMetricsPerEvent : 20;
    DigestSettings.maxAttrsPerEvent = maxAttrsPerEvent > 0 ? maxAttrsPerEvent : 20;
    DigestSettings.fallbackFailureCode = isBlank(fallbackFailureCode)
        ? DEFAULT_FALLBACK_FAILURE_CODE : fallbackFailureCode.trim();
    DigestSettings.fallbackRejectCode = isBlank(fallbackRejectCode)
        ? DEFAULT_FALLBACK_REJECT_CODE : fallbackRejectCode.trim();
    DigestSettings.excludePaths = excludePaths == null || excludePaths.isEmpty()
        ? DEFAULT_EXCLUDE_PATHS : Collections.unmodifiableList(new ArrayList<>(excludePaths));
  }

  public static void reset() {
    configure(true, "windy", "dev", 1.0D, 20, 20,
        DEFAULT_FALLBACK_FAILURE_CODE, DEFAULT_FALLBACK_REJECT_CODE, DEFAULT_EXCLUDE_PATHS);
  }

  public static List<String> defaultExcludePaths() {
    return DEFAULT_EXCLUDE_PATHS;
  }

  public static boolean isEnabled() {
    return enabled;
  }

  public static String getApp() {
    return app;
  }

  public static String getEnv() {
    return env;
  }

  public static double getDefaultSampleRate() {
    return defaultSampleRate;
  }

  public static int getMaxMetricsPerEvent() {
    return maxMetricsPerEvent;
  }

  public static int getMaxAttrsPerEvent() {
    return maxAttrsPerEvent;
  }

  public static String getFallbackFailureCode() {
    return fallbackFailureCode;
  }

  public static String getFallbackRejectCode() {
    return fallbackRejectCode;
  }

  public static List<String> getExcludePaths() {
    return excludePaths;
  }

  private static boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }
}
