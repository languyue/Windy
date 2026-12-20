package com.zj.service.service;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import org.apache.commons.lang.StringUtils;

/**
 * 环境时间字段统一使用 {@code yyyy-MM-dd HH:mm:ss} 与前端交互
 */
public final class EnvironmentTimeSupport {

  private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern(
      "yyyy-MM-dd HH:mm:ss");

  private EnvironmentTimeSupport() {
  }

  public static String format(Long millis) {
    if (millis == null) {
      return null;
    }
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(FORMATTER);
  }

  public static Long parse(String value) {
    if (StringUtils.isBlank(value)) {
      return null;
    }
    String text = value.trim();
    if (text.matches("\\d+")) {
      long number = Long.parseLong(text);
      return text.length() <= 10 ? number * 1000L : number;
    }
    String normalized = text.replace("T", " ").replace("/", "-");
    if (normalized.length() == 16) {
      normalized = normalized + ":00";
    }
    if (normalized.length() > 19) {
      normalized = normalized.substring(0, 19);
    }
    try {
      return LocalDateTime.parse(normalized, FORMATTER)
          .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    } catch (Exception e) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
  }

  public static String truncate(String text, int max) {
    if (text == null) {
      return null;
    }
    return text.length() <= max ? text : text.substring(0, max);
  }
}
