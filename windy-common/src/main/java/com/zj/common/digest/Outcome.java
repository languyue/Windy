package com.zj.common.digest;

/**
 * 摘要日志结果枚举及对应的日志级别。
 *
 * @author guyuelan
 */
public enum Outcome {
  SUCCESS("success", "INFO"),
  REJECT("reject", "WARN"),
  FAILURE("failure", "ERROR");

  private final String code;
  private final String level;

  Outcome(String code, String level) {
    this.code = code;
    this.level = level;
  }

  public String code() {
    return code;
  }

  public String level() {
    return level;
  }
}
