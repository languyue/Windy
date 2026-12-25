package com.zj.service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zj.contract.support.exception.ApiException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

/**
 * 环境时间字段格式化与解析回归：秒/毫秒时间戳、多种日期格式归一化与非法值报错。
 *
 * @author guyuelan
 */
public class EnvironmentTimeSupportTest {

  @Test
  void formatShouldReturnNullForNullAndFormatInSystemZone() {
    assertNull(EnvironmentTimeSupport.format(null));
    long millis = LocalDateTime.of(2024, 1, 2, 3, 4, 5)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    assertEquals("2024-01-02 03:04:05", EnvironmentTimeSupport.format(millis));
  }

  @Test
  void parseShouldReturnNullForBlank() {
    assertNull(EnvironmentTimeSupport.parse(null));
    assertNull(EnvironmentTimeSupport.parse(""));
    assertNull(EnvironmentTimeSupport.parse("   "));
  }

  @Test
  void parseShouldTreatTenDigitNumberAsSecondsAndLongerAsMillis() {
    assertEquals(1700000000000L, EnvironmentTimeSupport.parse("1700000000"));
    assertEquals(1700000000000L, EnvironmentTimeSupport.parse(" 1700000000 "));
    assertEquals(1700000000123L, EnvironmentTimeSupport.parse("1700000000123"));
  }

  @Test
  void parseShouldNormalizeDateTimeFormats() {
    long expected = LocalDateTime.of(2024, 1, 2, 3, 4, 5)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    assertEquals(expected, EnvironmentTimeSupport.parse("2024-01-02 03:04:05"));
    assertEquals(expected, EnvironmentTimeSupport.parse(" 2024-01-02 03:04:05 "));
    assertEquals(expected, EnvironmentTimeSupport.parse("2024-01-02T03:04:05"));
    assertEquals(expected, EnvironmentTimeSupport.parse("2024/01/02 03:04:05"));
    assertEquals(expected, EnvironmentTimeSupport.parse("2024-01-02 03:04:05.987"));
    long expectedMinute = LocalDateTime.of(2024, 1, 2, 3, 4, 0)
        .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    assertEquals(expectedMinute, EnvironmentTimeSupport.parse("2024-01-02 03:04"));
  }

  @Test
  void parseShouldThrowEnvironmentParamInvalidOnMalformedValue() {
    ApiException exception = assertThrows(ApiException.class,
        () -> EnvironmentTimeSupport.parse("2024-01-02"));
    assertEquals("Environment.000008", exception.getCode());
    assertEquals("环境连接参数不合法", exception.getMessage());
    assertEquals(400, exception.getHttpStatus());

    assertThrows(ApiException.class, () -> EnvironmentTimeSupport.parse("not-a-date"));
  }

  @Test
  void truncateShouldKeepShortTextAndCutLongText() {
    assertNull(EnvironmentTimeSupport.truncate(null, 5));
    assertEquals("abc", EnvironmentTimeSupport.truncate("abc", 5));
    assertEquals("abc", EnvironmentTimeSupport.truncate("abcde", 3));
    assertEquals("", EnvironmentTimeSupport.truncate("abc", 0));
  }
}
