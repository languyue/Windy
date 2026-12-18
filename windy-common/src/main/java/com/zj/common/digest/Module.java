package com.zj.common.digest;

/**
 * 摘要日志业务模块枚举，对应 event 命名的第一段。
 *
 * @author guyuelan
 */
public enum Module {
  WORKITEM("workitem"),
  FEATURE("feature"),
  PIPELINE("pipeline"),
  SERVICE("service"),
  USER("user"),
  AUTH("auth"),
  METRICS("metrics"),
  SYSTEM("system");

  private final String code;

  Module(String code) {
    this.code = code;
  }

  public String code() {
    return code;
  }
}
