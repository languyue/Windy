package com.zj.pipeline.git.hook;

import com.fasterxml.jackson.databind.JsonNode;
import org.apache.commons.lang.StringUtils;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/**
 * Webhook报文通用解析工具。
 *
 * @author guyuelan
 */
final class GitWebhookJson {

  private GitWebhookJson() {
  }

  static String text(JsonNode node, String... fields) {
    if (node == null) {
      return null;
    }
    JsonNode current = node;
    for (String field : fields) {
      if (current == null) {
        return null;
      }
      current = current.path(field);
    }
    if (current == null || current.isMissingNode() || current.isNull()) {
      return null;
    }
    return current.asText();
  }

  static Integer intValue(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    if (value.isNumber()) {
      return value.asInt();
    }
    try {
      return Integer.valueOf(value.asText());
    } catch (NumberFormatException e) {
      return null;
    }
  }

  static Boolean boolValue(JsonNode node, String field) {
    if (node == null) {
      return null;
    }
    JsonNode value = node.path(field);
    if (value.isMissingNode() || value.isNull()) {
      return null;
    }
    return value.asBoolean(false);
  }

  static Long timeValue(JsonNode node, String field) {
    String value = text(node, field);
    if (StringUtils.isBlank(value)) {
      return null;
    }
    try {
      return OffsetDateTime.parse(value, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli();
    } catch (Exception ignored) {
      try {
        return Instant.parse(value).toEpochMilli();
      } catch (Exception ignoredAgain) {
        return null;
      }
    }
  }

  static String firstNonBlank(String... values) {
    if (values == null) {
      return null;
    }
    for (String value : values) {
      if (StringUtils.isNotBlank(value)) {
        return value;
      }
    }
    return null;
  }

  static String normalizePrState(String rawState, boolean merged) {
    if (merged) {
      return "MERGED";
    }
    String state = rawState == null ? "" : rawState.trim().toLowerCase(Locale.ROOT);
    if ("open".equals(state) || "opened".equals(state)) {
      return "OPEN";
    }
    if ("merged".equals(state)) {
      return "MERGED";
    }
    if ("closed".equals(state)) {
      return "CLOSED";
    }
    return state.isEmpty() ? "OPEN" : state.toUpperCase(Locale.ROOT);
  }

  static String normalizeReviewState(String rawState) {
    if (rawState == null) {
      return null;
    }
    String state = rawState.trim().toLowerCase(Locale.ROOT).replace('-', '_');
    switch (state) {
      case "approved":
      case "approve":
        return "APPROVED";
      case "changes_requested":
      case "request_changes":
      case "requested_changes":
      case "rejected":
      case "reject":
        return "CHANGES_REQUESTED";
      case "commented":
      case "comment":
        return "COMMENTED";
      case "dismissed":
      case "dismiss":
        return "DISMISSED";
      case "pending":
      case "request_review":
        return "PENDING";
      default:
        return state.toUpperCase(Locale.ROOT);
    }
  }

  static String normalizeAction(String rawAction) {
    return rawAction == null ? "" : rawAction.trim().toLowerCase(Locale.ROOT);
  }

  static boolean isZeroSha(String sha) {
    if (StringUtils.isBlank(sha)) {
      return false;
    }
    String value = sha.trim();
    for (int i = 0; i < value.length(); i++) {
      if (value.charAt(i) != '0') {
        return false;
      }
    }
    return true;
  }
}
