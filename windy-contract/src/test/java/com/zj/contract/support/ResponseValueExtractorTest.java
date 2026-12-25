package com.zj.contract.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.support.json.ContractJson;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 响应字段提取测试：路径解析、列表下标、JsonNode 提取与按来源过滤的批量提取。
 *
 * @author guyuelan
 */
public class ResponseValueExtractorTest {

  @Test
  void extractShouldSupportDotPath() {
    Map<String, Object> response = new HashMap<>();
    Map<String, Object> data = new LinkedHashMap<>();
    data.put("status", "success");
    data.put("count", 2);
    response.put("data", data);

    assertEquals("success", ResponseValueExtractor.extract(response, "data.status"));
    assertEquals(2, ResponseValueExtractor.extract(response, "data.count"));
    assertNull(ResponseValueExtractor.extract(response, "data.missing"));
  }

  @Test
  void extractShouldSupportArrayIndexAndDollarPrefix() {
    Map<String, Object> first = new HashMap<>();
    first.put("name", "tom");
    Map<String, Object> second = new HashMap<>();
    second.put("name", "jerry");
    Map<String, Object> response = new HashMap<>();
    response.put("items", Arrays.asList(first, second));

    assertEquals("jerry", ResponseValueExtractor.extract(response, "items[1].name"));
    assertEquals("jerry", ResponseValueExtractor.extract(response, "$.items.1.name"));
    assertEquals("tom", ResponseValueExtractor.extract(response, "items[0].name"));
    assertNull(ResponseValueExtractor.extract(response, "items[5].name"));
    assertNull(ResponseValueExtractor.extract(response, "items[abc].name"));
  }

  @Test
  void extractShouldReturnNullForBlankOrNullInput() {
    Map<String, Object> response = Collections.singletonMap("a", 1);

    assertNull(ResponseValueExtractor.extract(null, "a"));
    assertNull(ResponseValueExtractor.extract(response, null));
    assertNull(ResponseValueExtractor.extract(response, "   "));
    assertNull(ResponseValueExtractor.extractValue(null, "a"));
    assertNull(ResponseValueExtractor.extractValue(response, null));
  }

  @Test
  void extractShouldReturnSourceWhenPathIsRoot() {
    Map<String, Object> response = Collections.singletonMap("a", 1);

    assertEquals(response, ResponseValueExtractor.extract(response, "$"));
    assertEquals(response, ResponseValueExtractor.extract(response, "$."));
  }

  @Test
  void extractShouldSupportJsonNode() {
    JsonNode tree = ContractJson.readTree("{\"data\":{\"list\":[{\"id\":10},{\"id\":20}],\"empty\":null}}");

    assertEquals(20, ResponseValueExtractor.extractValue(tree, "data.list[1].id"));
    assertNull(ResponseValueExtractor.extractValue(tree, "data.empty"));
    assertNull(ResponseValueExtractor.extractValue(tree, "data.list[9].id"));
  }

  @Test
  void extractAllShouldFilterBySourceAndKeepOrder() {
    Map<String, Object> response = new LinkedHashMap<>();
    response.put("id", 100);
    response.put("token", "abc");
    response.put("empty", null);

    List<ActionDefinition.ExtractDef> extracts = new ArrayList<>();
    extracts.add(extract(" requestId ", "id", null));
    extracts.add(extract("token", "token", " trigger "));
    extracts.add(extract("pollValue", "token", "poll"));
    extracts.add(extract("missing", "empty", "trigger"));
    extracts.add(extract(null, "id", "trigger"));
    extracts.add(extract("noPath", " ", "trigger"));
    extracts.add(extract("second", "id", "trigger"));

    Map<String, Object> triggerResult = ResponseValueExtractor.extractAll(response, extracts,
        ResponseValueExtractor.SOURCE_TRIGGER);

    assertEquals(Arrays.asList("requestId", "token", "second"),
        new ArrayList<>(triggerResult.keySet()));
    assertEquals(100, triggerResult.get("requestId"));
    assertEquals("abc", triggerResult.get("token"));

    Map<String, Object> pollResult = ResponseValueExtractor.extractAll(response, extracts,
        ResponseValueExtractor.SOURCE_POLL);

    assertEquals(Collections.singletonMap("pollValue", "abc"), pollResult);
  }

  @Test
  void extractAllShouldReturnEmptyWhenResponseOrExtractsMissing() {
    assertTrue(ResponseValueExtractor.extractAll(null,
        Collections.singletonList(extract("a", "a", "trigger")), "trigger").isEmpty());
    assertTrue(ResponseValueExtractor.extractAll(Collections.singletonMap("a", 1), null, "trigger").isEmpty());
    assertTrue(ResponseValueExtractor.extractAll(Collections.singletonMap("a", 1),
        Collections.emptyList(), "trigger").isEmpty());
  }

  private ActionDefinition.ExtractDef extract(String name, String path, String source) {
    ActionDefinition.ExtractDef def = new ActionDefinition.ExtractDef();
    def.setName(name);
    def.setPath(path);
    def.setSource(source);
    return def;
  }
}
