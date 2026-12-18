package com.zj.common.digest;

/**
 * 异常映射后的摘要错误信息。
 *
 * @author guyuelan
 */
public final class DigestFailure {

  private final String code;
  private final String message;
  private final Outcome outcome;

  public DigestFailure(String code, String message, Outcome outcome) {
    this.code = code;
    this.message = message;
    this.outcome = outcome;
  }

  public String getCode() {
    return code;
  }

  public String getMessage() {
    return message;
  }

  public Outcome getOutcome() {
    return outcome;
  }
}
