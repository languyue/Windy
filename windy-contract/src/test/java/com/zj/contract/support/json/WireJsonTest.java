package com.zj.contract.support.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * HTTP 传输专用序列化测试：null 字段按既有 fastjson 语义补齐为空字符串/0/false/空数组。
 *
 * @author guyuelan
 */
public class WireJsonTest {

  @Test
  void writeShouldFillNullFieldsWithEmptyValues() {
    WirePayload payload = new WirePayload();

    String json = WireJson.write(payload);

    assertTrue(json.contains("\"name\":\"\""));
    assertTrue(json.contains("\"count\":0"));
    assertTrue(json.contains("\"enabled\":false"));
    assertTrue(json.contains("\"items\":[]"));
    assertTrue(json.contains("\"array\":[]"));
    assertTrue(json.contains("\"nested\":null"), "未声明类型的对象保持 null 输出");
  }

  @Test
  void writeShouldKeepNonNullValues() {
    WirePayload payload = new WirePayload();
    payload.setName("demo");
    payload.setCount(12);
    payload.setEnabled(true);
    payload.setItems(Arrays.asList("a"));
    payload.setArray(new String[]{"x"});
    WirePayload nested = new WirePayload();
    nested.setName("inner");
    payload.setNested(nested);

    String json = WireJson.write(payload);

    assertTrue(json.contains("\"name\":\"demo\""));
    assertTrue(json.contains("\"count\":12"));
    assertTrue(json.contains("\"enabled\":true"));
    assertTrue(json.contains("\"items\":[\"a\"]"));
    assertTrue(json.contains("\"array\":[\"x\"]"));
    assertTrue(json.contains("\"nested\":{"));
    assertTrue(json.contains("\"name\":\"inner\""));
  }

  @Test
  void writeEmptyBeanShouldReturnEmptyObject() {
    assertEquals("{}", WireJson.write(new EmptyBean()));
  }

  @Test
  void writeNullShouldReturnNullLiteral() {
    assertEquals("null", WireJson.write(null));
  }

  public static class WirePayload {

    private String name;

    private Integer count;

    private Boolean enabled;

    private List<String> items;

    private String[] array;

    private Object nested;

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public Integer getCount() {
      return count;
    }

    public void setCount(Integer count) {
      this.count = count;
    }

    public Boolean getEnabled() {
      return enabled;
    }

    public void setEnabled(Boolean enabled) {
      this.enabled = enabled;
    }

    public List<String> getItems() {
      return items;
    }

    public void setItems(List<String> items) {
      this.items = items;
    }

    public String[] getArray() {
      return array;
    }

    public void setArray(String[] array) {
      this.array = array;
    }

    public Object getNested() {
      return nested;
    }

    public void setNested(Object nested) {
      this.nested = nested;
    }
  }

  public static class EmptyBean {
  }
}
