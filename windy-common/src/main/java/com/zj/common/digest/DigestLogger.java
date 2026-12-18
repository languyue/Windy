package com.zj.common.digest;

import com.zj.common.utils.TraceUtils;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 摘要日志组装与发射：补齐 timestamp/app/env/duration_ms 后输出单行 JSON 到独立 logger "DIGEST"。
 *
 * <p>发射全程 fail-safe，任何序列化/输出异常都不会影响业务主流程。</p>
 *
 * @author guyuelan
 */
public final class DigestLogger {

  public static final String DIGEST_LOGGER_NAME = "DIGEST";
  private static final Logger DIGEST_LOGGER = LoggerFactory.getLogger(DIGEST_LOGGER_NAME);
  private static final DateTimeFormatter TIMESTAMP_FORMATTER =
      DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC);
  private static final int MAX_TEXT_LENGTH = 200;

  private DigestLogger() {
  }

  public static void emit(DigestContext context) {
    if (context == null || !DigestSettings.isEnabled()) {
      return;
    }
    if (!context.tryMarkEmitted()) {
      return;
    }
    try {
      Outcome outcome = context.getOutcome() == null ? Outcome.SUCCESS : context.getOutcome();
      double sampleRate = SamplePolicy.resolveRate(outcome, context.getSampleRate());
      if (!SamplePolicy.shouldEmit(outcome, sampleRate)) {
        return;
      }
      String json = render(context, Instant.now(), sampleRate);
      if (outcome == Outcome.FAILURE) {
        DIGEST_LOGGER.error(json);
      } else if (outcome == Outcome.REJECT) {
        DIGEST_LOGGER.warn(json);
      } else {
        DIGEST_LOGGER.info(json);
      }
    } catch (Throwable ignored) {
      // 摘要日志失败隔离
    }
  }

  static String render(DigestContext context, Instant timestamp, double sampleRate) {
    Outcome outcome = context.getOutcome() == null ? Outcome.SUCCESS : context.getOutcome();
    String errorCode = nullToEmpty(context.getErrorCode());
    if (outcome != Outcome.SUCCESS && isBlank(errorCode)) {
      errorCode = outcome == Outcome.REJECT
          ? DigestSettings.getFallbackRejectCode() : DigestSettings.getFallbackFailureCode();
    }
    if (outcome == Outcome.SUCCESS) {
      errorCode = "";
    }
    String errorMsg = outcome == Outcome.SUCCESS
        ? "" : truncate(nullToEmpty(context.getErrorMsg()), MAX_TEXT_LENGTH);
    String message = truncate(EventDictionary.resolveMessage(context), MAX_TEXT_LENGTH);
    String traceId = isBlank(context.getTraceId())
        ? nullToEmpty(TraceUtils.getTraceId()) : context.getTraceId();

    StringBuilder json = new StringBuilder(512);
    json.append('{');
    appendStringField(json, "timestamp", TIMESTAMP_FORMATTER.format(timestamp), true);
    appendStringField(json, "level", outcome.level(), false);
    appendStringField(json, "app", DigestSettings.getApp(), false);
    appendStringField(json, "env", DigestSettings.getEnv(), false);
    appendStringField(json, "module", context.getModule() == null ? "" : context.getModule().code(), false);
    appendStringField(json, "event", nullToEmpty(context.getEvent()), false);
    appendStringField(json, "outcome", outcome.code(), false);
    appendStringField(json, "error_code", errorCode, false);
    appendNumberField(json, "duration_ms", context.durationMs(), false);
    appendStringField(json, "message", message, false);
    appendStringField(json, "trace_id", traceId, false);
    appendStringField(json, "span_id", nullToEmpty(context.getSpanId()), false);
    appendStringField(json, "biz_key", nullToEmpty(context.getBizKey()), false);
    appendStringField(json, "actor_id", nullToEmpty(context.getActorId()), false);
    appendStringField(json, "actor_name", nullToEmpty(context.getActorName()), false);
    appendStringField(json, "subject_type", nullToEmpty(context.getSubjectType()), false);
    appendStringField(json, "subject_id", nullToEmpty(context.getSubjectId()), false);
    appendStringField(json, "subject_name", nullToEmpty(context.getSubjectName()), false);
    appendStringField(json, "error_msg", errorMsg, false);
    appendRawNumberField(json, "sample_rate", Double.toString(sampleRate), false);

    Map<String, Object> attrs = new TreeMap<>(context.getAttrs());
    if (!attrs.isEmpty()) {
      json.append(",\"attrs\":{");
      boolean first = true;
      for (Map.Entry<String, Object> entry : attrs.entrySet()) {
        if (!first) {
          json.append(',');
        }
        first = false;
        appendQuoted(json, entry.getKey());
        json.append(':');
        appendAttrValue(json, entry.getValue());
      }
      json.append('}');
    }

    Map<String, Double> metrics = new TreeMap<>(context.getMetrics());
    if (!metrics.isEmpty()) {
      json.append(",\"metrics\":{");
      boolean first = true;
      for (Map.Entry<String, Double> entry : metrics.entrySet()) {
        if (!first) {
          json.append(',');
        }
        first = false;
        appendQuoted(json, entry.getKey());
        json.append(':').append(formatMetricValue(entry.getValue()));
      }
      json.append('}');
    }
    json.append('}');
    return json.toString();
  }

  private static void appendStringField(StringBuilder json, String name, String value, boolean first) {
    if (!first) {
      json.append(',');
    }
    appendQuoted(json, name);
    json.append(':');
    appendQuoted(json, value == null ? "" : value);
  }

  private static void appendNumberField(StringBuilder json, String name, long value, boolean first) {
    if (!first) {
      json.append(',');
    }
    appendQuoted(json, name);
    json.append(':').append(value);
  }

  private static void appendRawNumberField(StringBuilder json, String name, String value, boolean first) {
    if (!first) {
      json.append(',');
    }
    appendQuoted(json, name);
    json.append(':').append(value);
  }

  private static void appendAttrValue(StringBuilder json, Object value) {
    if (value instanceof Boolean) {
      json.append(value);
    } else if (value instanceof Number) {
      Number number = (Number) value;
      if (number instanceof Double || number instanceof Float) {
        json.append(formatMetricValue(number.doubleValue()));
      } else {
        json.append(number);
      }
    } else {
      appendQuoted(json, String.valueOf(value));
    }
  }

  private static String formatMetricValue(double value) {
    if (Double.isNaN(value) || Double.isInfinite(value)) {
      return "0";
    }
    if (value == Math.rint(value) && Math.abs(value) < 1.0E15D) {
      return Long.toString((long) value);
    }
    return Double.toString(value);
  }

  private static void appendQuoted(StringBuilder json, String value) {
    json.append('"');
    if (value != null) {
      for (int i = 0; i < value.length(); i++) {
        char character = value.charAt(i);
        switch (character) {
          case '"':
            json.append("\\\"");
            break;
          case '\\':
            json.append("\\\\");
            break;
          case '\b':
            json.append("\\b");
            break;
          case '\f':
            json.append("\\f");
            break;
          case '\n':
            json.append("\\n");
            break;
          case '\r':
            json.append("\\r");
            break;
          case '\t':
            json.append("\\t");
            break;
          default:
            if (character < 0x20) {
              json.append(String.format("\\u%04x", (int) character));
            } else {
              json.append(character);
            }
        }
      }
    }
    json.append('"');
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

  private static boolean isBlank(String value) {
    return value == null || value.trim().isEmpty();
  }

  private static String nullToEmpty(String value) {
    return value == null ? "" : value;
  }
}
