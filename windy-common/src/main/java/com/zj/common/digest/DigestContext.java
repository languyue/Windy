package com.zj.common.digest;

import com.zj.common.utils.TraceUtils;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

/**
 * 一次摘要事件的可变上下文：字段、attrs、metrics 收集器；线程安全，可被同事务异步子线程共享写入。
 *
 * @author guyuelan
 */
public final class DigestContext {

  public static final String SYSTEM_ACTOR = "system";
  public static final Pattern KEY_PATTERN = Pattern.compile("^[a-z][a-z0-9_]{1,47}$");

  private static final int MAX_ATTR_VALUE_LENGTH = 256;
  private static final int MAX_ERROR_MSG_LENGTH = 200;

  private final Module module;
  private volatile String event;
  private volatile String actorId;
  private volatile String actorName;
  private volatile String subjectType;
  private volatile String subjectId;
  private volatile String subjectName;
  private volatile String bizKey;
  private volatile String traceId;
  private volatile String spanId;
  private volatile String message;
  private volatile String errorCode;
  private volatile String errorMsg;
  private volatile Outcome outcome = Outcome.SUCCESS;
  private final double sampleRate;
  private final long startNanos;
  private final ConcurrentHashMap<String, Object> attrs = new ConcurrentHashMap<>();
  private final ConcurrentHashMap<String, Double> metrics = new ConcurrentHashMap<>();
  private final AtomicBoolean emitted = new AtomicBoolean(false);
  private final AtomicInteger depth = new AtomicInteger(1);

  DigestContext(AccessSpec spec) {
    this.module = spec.getModule();
    this.event = spec.getEvent();
    this.actorId = defaultIfBlank(spec.getActorId(), SYSTEM_ACTOR);
    this.actorName = defaultIfBlank(spec.getActorName(), SYSTEM_ACTOR);
    this.subjectType = nullToEmpty(spec.getSubjectType());
    this.subjectId = nullToEmpty(spec.getSubjectId());
    this.subjectName = nullToEmpty(spec.getSubjectName());
    this.bizKey = nullToEmpty(spec.getBizKey());
    this.traceId = defaultIfBlank(spec.getTraceId(), nullToEmpty(TraceUtils.getTraceId()));
    this.spanId = nullToEmpty(spec.getSpanId());
    this.message = nullToEmpty(spec.getMessage());
    this.sampleRate = spec.getSampleRate();
    this.startNanos = System.nanoTime();
  }

  public DigestContext event(String event) {
    if (event != null && !event.trim().isEmpty()) {
      this.event = event.trim();
    }
    return this;
  }

  public DigestContext subject(String type, String id, String name) {
    subjectType(type);
    if (id != null) {
      this.subjectId = id;
    }
    if (name != null) {
      this.subjectName = name;
    }
    return this;
  }

  public DigestContext subjectType(String subjectType) {
    if (subjectType != null) {
      this.subjectType = subjectType;
    }
    return this;
  }

  public DigestContext subjectId(String subjectId) {
    if (subjectId != null) {
      this.subjectId = subjectId;
    }
    return this;
  }

  public DigestContext subjectName(String subjectName) {
    if (subjectName != null) {
      this.subjectName = subjectName;
    }
    return this;
  }

  public DigestContext bizKey(String bizKey) {
    if (bizKey != null) {
      this.bizKey = bizKey;
    }
    return this;
  }

  public DigestContext actor(String id, String name) {
    if (id != null && !id.trim().isEmpty()) {
      this.actorId = id.trim();
    }
    if (name != null && !name.trim().isEmpty()) {
      this.actorName = name.trim();
    }
    return this;
  }

  public DigestContext spanId(String spanId) {
    if (spanId != null) {
      this.spanId = spanId;
    }
    return this;
  }

  public DigestContext message(String message) {
    if (message != null) {
      this.message = message;
    }
    return this;
  }

  /**
   * 添加检索用扩展属性；key 非法、值超限或达到单条上限时静默忽略。
   */
  public DigestContext attr(String key, Object value) {
    if (!isValidKey(key) || value == null) {
      return this;
    }
    if (!attrs.containsKey(key) && attrs.size() >= DigestSettings.getMaxAttrsPerEvent()) {
      return this;
    }
    Object normalized = normalizeAttrValue(value);
    if (normalized != null) {
      attrs.put(key, normalized);
    }
    return this;
  }

  /**
   * 标记为业务拒绝（校验不通过、权限不足、防重入、终态不可变等），failure 优先级更高。
   */
  public DigestContext reject(String code, String msg) {
    if (outcome == Outcome.FAILURE) {
      return this;
    }
    this.outcome = Outcome.REJECT;
    applyError(code, msg);
    return this;
  }

  /**
   * 标记为执行失败（未预期异常、依赖/执行失败）。
   */
  public DigestContext fail(String code, String msg) {
    this.outcome = Outcome.FAILURE;
    applyError(code, msg);
    return this;
  }

  public DigestContext fail(String msg) {
    return fail(null, msg);
  }

  void incrementMetric(String key, double delta) {
    if (!isValidKey(key) || Double.isNaN(delta) || Double.isInfinite(delta)) {
      return;
    }
    if (!metrics.containsKey(key) && metrics.size() >= DigestSettings.getMaxMetricsPerEvent()) {
      return;
    }
    metrics.merge(key, delta, (oldValue, value) -> oldValue + value);
  }

  void setMetric(String key, double value) {
    if (!isValidKey(key) || Double.isNaN(value) || Double.isInfinite(value)) {
      return;
    }
    if (!metrics.containsKey(key) && metrics.size() >= DigestSettings.getMaxMetricsPerEvent()) {
      return;
    }
    metrics.put(key, value);
  }

  boolean retain() {
    depth.incrementAndGet();
    return true;
  }

  boolean release() {
    return depth.decrementAndGet() <= 0;
  }

  boolean tryMarkEmitted() {
    return emitted.compareAndSet(false, true);
  }

  public boolean isEmitted() {
    return emitted.get();
  }

  public long durationMs() {
    long duration = (System.nanoTime() - startNanos) / 1_000_000L;
    return Math.max(duration, 0L);
  }

  public Module getModule() {
    return module;
  }

  public String getEvent() {
    return event;
  }

  public String getActorId() {
    return actorId;
  }

  public String getActorName() {
    return actorName;
  }

  public String getSubjectType() {
    return subjectType;
  }

  public String getSubjectId() {
    return subjectId;
  }

  public String getSubjectName() {
    return subjectName;
  }

  public String getBizKey() {
    return bizKey;
  }

  public String getTraceId() {
    return traceId;
  }

  public String getSpanId() {
    return spanId;
  }

  public String getMessage() {
    return message;
  }

  public String getErrorCode() {
    return errorCode;
  }

  public String getErrorMsg() {
    return errorMsg;
  }

  public Outcome getOutcome() {
    return outcome;
  }

  public double getSampleRate() {
    return sampleRate;
  }

  public Map<String, Object> getAttrs() {
    return attrs;
  }

  public Map<String, Double> getMetrics() {
    return metrics;
  }

  private void applyError(String code, String msg) {
    if (code != null && !code.trim().isEmpty()) {
      this.errorCode = code.trim();
    }
    if (msg != null) {
      this.errorMsg = truncate(msg, MAX_ERROR_MSG_LENGTH);
    }
  }

  private static Object normalizeAttrValue(Object value) {
    if (value instanceof Boolean) {
      return value;
    }
    if (value instanceof Number) {
      Number number = (Number) value;
      double doubleValue = number.doubleValue();
      if (Double.isNaN(doubleValue) || Double.isInfinite(doubleValue)) {
        return null;
      }
      return value;
    }
    if (value instanceof CharSequence || value instanceof Character) {
      return truncate(value.toString(), MAX_ATTR_VALUE_LENGTH);
    }
    return truncate(String.valueOf(value), MAX_ATTR_VALUE_LENGTH);
  }

  private static String truncate(String value, int maxLength) {
    if (value == null) {
      return "";
    }
    if (value.length() <= maxLength) {
      return value;
    }
    return value.substring(0, maxLength);
  }

  private static boolean isValidKey(String key) {
    return key != null && KEY_PATTERN.matcher(key).matches();
  }

  private static String defaultIfBlank(String value, String defaultValue) {
    return value == null || value.trim().isEmpty() ? defaultValue : value;
  }

  private static String nullToEmpty(String value) {
    return value == null ? "" : value;
  }
}
