package com.zj.contract.support;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 裸 ${key} 占位符解析：命中变量时替换，未命中时保留原样（跨节点变量在运行期由拦截器补齐）。
 *
 * @author guyuelan
 */
public final class PlaceholderResolver {

  private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{([A-Za-z_][A-Za-z0-9_.]*)}");

  private PlaceholderResolver() {
  }

  public static String resolve(String text, Map<String, ?> variables) {
    if (Objects.isNull(text) || text.isEmpty() || text.indexOf("${") < 0
        || Objects.isNull(variables) || variables.isEmpty()) {
      return text;
    }
    Matcher matcher = PLACEHOLDER.matcher(text);
    StringBuffer buffer = new StringBuffer();
    while (matcher.find()) {
      String key = matcher.group(1);
      Object value = variables.get(key);
      if (Objects.isNull(value)) {
        matcher.appendReplacement(buffer, Matcher.quoteReplacement(matcher.group(0)));
        continue;
      }
      matcher.appendReplacement(buffer, Matcher.quoteReplacement(String.valueOf(value)));
    }
    matcher.appendTail(buffer);
    return buffer.toString();
  }

  /**
   * 递归解析 Map/List/String 结构中的占位符，非字符串叶子节点原样保留
   */
  public static Object resolveObject(Object value, Map<String, ?> variables) {
    if (Objects.isNull(value)) {
      return null;
    }
    if (value instanceof String) {
      return resolve((String) value, variables);
    }
    if (value instanceof Map) {
      Map<String, Object> result = new LinkedHashMap<>();
      ((Map<?, ?>) value).forEach(
          (key, item) -> result.put(String.valueOf(key), resolveObject(item, variables)));
      return result;
    }
    if (value instanceof List) {
      List<Object> result = new ArrayList<>();
      for (Object item : (List<?>) value) {
        result.add(resolveObject(item, variables));
      }
      return result;
    }
    return value;
  }

  public static List<String> collect(String text) {
    List<String> keys = new ArrayList<>();
    if (Objects.isNull(text) || text.indexOf("${") < 0) {
      return keys;
    }
    Matcher matcher = PLACEHOLDER.matcher(text);
    while (matcher.find()) {
      String key = matcher.group(1);
      if (!keys.contains(key)) {
        keys.add(key);
      }
    }
    return keys;
  }
}
