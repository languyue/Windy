package com.zj.common.digest;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 异常到摘要错误信息的映射注册表；业务模块通过 {@link DigestErrorMapper} 扩展，未命中时走兜底系统码。
 *
 * @author guyuelan
 */
public final class DigestErrors {

  private static final CopyOnWriteArrayList<DigestErrorMapper> MAPPERS = new CopyOnWriteArrayList<>();

  private DigestErrors() {
  }

  public static void register(DigestErrorMapper mapper) {
    if (mapper != null && !MAPPERS.contains(mapper)) {
      MAPPERS.add(mapper);
    }
  }

  public static void unregister(DigestErrorMapper mapper) {
    if (mapper != null) {
      MAPPERS.remove(mapper);
    }
  }

  public static void clear() {
    MAPPERS.clear();
  }

  public static DigestFailure map(Throwable throwable) {
    if (throwable != null) {
      for (DigestErrorMapper mapper : MAPPERS) {
        try {
          DigestFailure failure = mapper.map(throwable);
          if (failure != null) {
            return normalize(failure);
          }
        } catch (Throwable ignored) {
          // mapper 自身异常不能影响主流程
        }
      }
    }
    return fallback(throwable);
  }

  private static DigestFailure normalize(DigestFailure failure) {
    Outcome outcome = failure.getOutcome() == null ? Outcome.FAILURE : failure.getOutcome();
    String code = failure.getCode();
    if (code == null || code.trim().isEmpty()) {
      code = outcome == Outcome.REJECT
          ? DigestSettings.getFallbackRejectCode() : DigestSettings.getFallbackFailureCode();
    }
    String message = failure.getMessage();
    if (message == null || message.trim().isEmpty()) {
      message = "unknown error";
    }
    return new DigestFailure(code, message, outcome);
  }

  private static DigestFailure fallback(Throwable throwable) {
    String code = DigestSettings.getFallbackFailureCode();
    if (throwable == null) {
      return new DigestFailure(code, "unknown error", Outcome.FAILURE);
    }
    String message = throwable.getMessage();
    if (message == null || message.trim().isEmpty()) {
      message = throwable.getClass().getSimpleName();
    }
    return new DigestFailure(code, message, Outcome.FAILURE);
  }
}
