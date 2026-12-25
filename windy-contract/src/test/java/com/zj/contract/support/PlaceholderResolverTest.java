package com.zj.contract.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 裸占位符解析行为测试：命中替换、未命中保留原样、递归结构解析与变量收集。
 *
 * @author guyuelan
 */
public class PlaceholderResolverTest {

  @Test
  void resolveShouldReplaceMatchedPlaceholders() {
    Map<String, Object> variables = new HashMap<>();
    variables.put("host", "example.com");
    variables.put("port", 8080);

    String result = PlaceholderResolver.resolve("http://${host}:${port}/api", variables);

    assertEquals("http://example.com:8080/api", result);
  }

  @Test
  void resolveShouldKeepUnknownPlaceholdersAsIs() {
    Map<String, Object> variables = Collections.singletonMap("known", "value");

    String result = PlaceholderResolver.resolve("${known}-${unknown}-${other.key}", variables);

    assertEquals("value-${unknown}-${other.key}", result);
  }

  @Test
  void resolveShouldKeepInvalidPlaceholderSyntax() {
    Map<String, Object> variables = Collections.singletonMap("key", "value");

    assertEquals("${1abc}-${}",
        PlaceholderResolver.resolve("${1abc}-${}", variables));
  }

  @Test
  void resolveShouldHandleDollarAndBackslashInValue() {
    Map<String, Object> variables = new HashMap<>();
    variables.put("price", "$100\\path");

    assertEquals("cost: $100\\path",
        PlaceholderResolver.resolve("cost: ${price}", variables));
  }

  @Test
  void resolveShouldReturnOriginalWhenTextOrVariablesMissing() {
    Map<String, Object> variables = Collections.singletonMap("key", "value");

    assertNull(PlaceholderResolver.resolve(null, variables));
    assertEquals("", PlaceholderResolver.resolve("", variables));
    assertEquals("plain", PlaceholderResolver.resolve("plain", variables));
    assertEquals("${key}", PlaceholderResolver.resolve("${key}", null));
    assertEquals("${key}", PlaceholderResolver.resolve("${key}", Collections.emptyMap()));
  }

  @Test
  void resolveObjectShouldResolveNestedMapAndList() {
    Map<String, Object> variables = new HashMap<>();
    variables.put("env", "prod");
    variables.put("id", 12);

    Map<String, Object> nested = new LinkedHashMap<>();
    nested.put("name", "${env}-task");
    nested.put("count", 3);

    List<Object> list = new ArrayList<>();
    list.add("${env}");
    list.add(12);
    list.add(nested);

    Map<String, Object> root = new LinkedHashMap<>();
    root.put("url", "https://${env}.com/${id}");
    root.put("list", list);

    @SuppressWarnings("unchecked")
    Map<String, Object> result = (Map<String, Object>) PlaceholderResolver.resolveObject(root, variables);

    assertEquals("https://prod.com/12", result.get("url"));
    List<?> resultList = (List<?>) result.get("list");
    assertEquals("prod", resultList.get(0));
    assertEquals(12, resultList.get(1));
    @SuppressWarnings("unchecked")
    Map<String, Object> resultNested = (Map<String, Object>) resultList.get(2);
    assertEquals("prod-task", resultNested.get("name"));
    assertEquals(3, resultNested.get("count"));
  }

  @Test
  void resolveObjectShouldKeepNonStringLeafAndHandleNull() {
    Map<String, Object> variables = Collections.singletonMap("key", "value");

    assertNull(PlaceholderResolver.resolveObject(null, variables));
    assertEquals(Boolean.TRUE, PlaceholderResolver.resolveObject(Boolean.TRUE, variables));
    assertEquals(5, PlaceholderResolver.resolveObject(5, variables));
  }

  @Test
  void collectShouldReturnDistinctKeysInOrder() {
    List<String> keys = PlaceholderResolver.collect("${b}-${a}-${b}-${c.d}");

    assertEquals(Arrays.asList("b", "a", "c.d"), keys);
  }

  @Test
  void collectShouldReturnEmptyListWhenNoPlaceholder() {
    assertTrue(PlaceholderResolver.collect(null).isEmpty());
    assertTrue(PlaceholderResolver.collect("").isEmpty());
    assertTrue(PlaceholderResolver.collect("no placeholder").isEmpty());
  }
}
