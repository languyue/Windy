package com.zj.common.digest;

/**
 * 摘要日志入口声明：描述一次业务事务的模块、事件与初始上下文。
 *
 * @author guyuelan
 */
public final class AccessSpec {

  private final Module module;
  private final String event;
  private String actorId = DigestContext.SYSTEM_ACTOR;
  private String actorName = DigestContext.SYSTEM_ACTOR;
  private String bizKey = "";
  private String subjectType = "";
  private String subjectId = "";
  private String subjectName = "";
  private String traceId = "";
  private String spanId = "";
  private String message = "";
  private double sampleRate = 1.0D;

  private AccessSpec(Module module, String event) {
    this.module = module;
    this.event = event;
  }

  public static AccessSpec of(Module module, String event) {
    if (module == null) {
      throw new IllegalArgumentException("digest module must not be null");
    }
    if (event == null || event.trim().isEmpty()) {
      throw new IllegalArgumentException("digest event must not be blank");
    }
    return new AccessSpec(module, event.trim());
  }

  public AccessSpec actor(String actorId, String actorName) {
    if (actorId != null && !actorId.trim().isEmpty()) {
      this.actorId = actorId.trim();
    }
    if (actorName != null && !actorName.trim().isEmpty()) {
      this.actorName = actorName.trim();
    }
    return this;
  }

  public AccessSpec bizKey(String bizKey) {
    if (bizKey != null) {
      this.bizKey = bizKey;
    }
    return this;
  }

  public AccessSpec subjectType(String subjectType) {
    if (subjectType != null) {
      this.subjectType = subjectType;
    }
    return this;
  }

  public AccessSpec subject(String type, String id, String name) {
    subjectType(type);
    if (id != null) {
      this.subjectId = id;
    }
    if (name != null) {
      this.subjectName = name;
    }
    return this;
  }

  public AccessSpec subjectId(String subjectId) {
    if (subjectId != null) {
      this.subjectId = subjectId;
    }
    return this;
  }

  public AccessSpec subjectName(String subjectName) {
    if (subjectName != null) {
      this.subjectName = subjectName;
    }
    return this;
  }

  public AccessSpec traceId(String traceId) {
    if (traceId != null) {
      this.traceId = traceId;
    }
    return this;
  }

  public AccessSpec spanId(String spanId) {
    if (spanId != null) {
      this.spanId = spanId;
    }
    return this;
  }

  public AccessSpec message(String message) {
    if (message != null) {
      this.message = message;
    }
    return this;
  }

  public AccessSpec sampleRate(double sampleRate) {
    this.sampleRate = sampleRate;
    return this;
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

  public String getBizKey() {
    return bizKey;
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

  public String getTraceId() {
    return traceId;
  }

  public String getSpanId() {
    return spanId;
  }

  public String getMessage() {
    return message;
  }

  public double getSampleRate() {
    return sampleRate;
  }
}
