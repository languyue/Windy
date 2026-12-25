package com.zj.contract.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.support.json.ContractJson;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 响应字段提取：支持 a.b.c / a[0].b / a.0.b 与 $ 前缀，
 * source 区分主请求响应（trigger）与轮询响应（poll）。
 *
 * @author guyuelan
 */
public final class ResponseValueExtractor {

  public static final String SOURCE_TRIGGER = "trigger";
  public static final String SOURCE_POLL = "poll";

  private ResponseValueExtractor() {
  }

  public static Object extract(Map<String, Object> response, String path) {
    if (Objects.isNull(response) || Objects.isNull(path)) {
      return null;
    }
    return extractValue(response, path);
  }

  public static Object extractValue(Object source, String path) {
    if (Objects.isNull(source) || Objects.isNull(path)) {
      return null;
    }
    String normalized = path.trim();
    if (normalized.isEmpty()) {
      return null;
    }
    if (normalized.startsWith("$")) {
      normalized = normalized.substring(1);
    }
    normalized = normalized.replace("[", ".").replace("]", "");
    while (normalized.startsWith(".")) {
      normalized = normalized.substring(1);
    }
    if (normalized.isEmpty()) {
      return source;
    }
    Object current = source;
    for (String segment : normalized.split("\\.")) {
      if (segment.isEmpty()) {
        continue;
      }
      current = step(current, segment);
      if (Objects.isNull(current)) {
        return null;
      }
    }
    return current;
  }

  /**
   * 只提取值非空的字段，返回按定义顺序排列的变量表
   */
  public static Map<String, Object> extractAll(Map<String, Object> response,
      List<ActionDefinition.ExtractDef> extracts, String source) {
    Map<String, Object> result = new LinkedHashMap<>();
    if (Objects.isNull(response) || Objects.isNull(extracts) || extracts.isEmpty()) {
      return result;
    }
    for (ActionDefinition.ExtractDef extract : extracts) {
      if (Objects.isNull(extract) || isBlank(extract.getName()) || isBlank(extract.getPath())) {
        continue;
      }
      String itemSource = isBlank(extract.getSource()) ? SOURCE_TRIGGER : extract.getSource().trim();
      if (!Objects.equals(source, itemSource)) {
        continue;
      }
      Object value = extract(response, extract.getPath());
      if (Objects.nonNull(value)) {
        result.put(extract.getName().trim(), value);
      }
    }
    return result;
  }

  private static Object step(Object current, String segment) {
    if (current instanceof Map) {
      return ((Map<?, ?>) current).get(segment);
    }
    if (current instanceof List) {
      Integer index = parseIndex(segment);
      if (Objects.isNull(index)) {
        return null;
      }
      List<?> list = (List<?>) current;
      return index >= 0 && index < list.size() ? list.get(index) : null;
    }
    if (current instanceof JsonNode) {
      JsonNode node = (JsonNode) current;
      if (node.isArray()) {
        Integer index = parseIndex(segment);
        if (Objects.isNull(index)) {
          return null;
        }
        return index >= 0 && index < node.size() ? convertNode(node.get(index)) : null;
      }
      if (node.isObject()) {
        return convertNode(node.get(segment));
      }
      return null;
    }
    return null;
  }

  private static Object convertNode(JsonNode node) {
    if (Objects.isNull(node) || node.isNull()) {
      return null;
    }
    return ContractJson.convert(node, Object.class);
  }

  private static Integer parseIndex(String segment) {
    try {
      return Integer.valueOf(segment);
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }
}
