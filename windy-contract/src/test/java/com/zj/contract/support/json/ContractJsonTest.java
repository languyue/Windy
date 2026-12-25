package com.zj.contract.support.json;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.core.type.TypeReference;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 契约层 JSON 出入口测试：空入参、未知字段忽略、浮点精度与异常包装。
 *
 * @author guyuelan
 */
public class ContractJsonTest {

  @Test
  void readShouldReturnNullForBlankJson() {
    assertNull(ContractJson.read(null, Sample.class));
    assertNull(ContractJson.read("  ", Sample.class));
    assertNull(ContractJson.readMap(null));
    assertNull(ContractJson.readList(null, Sample.class));
    assertNull(ContractJson.readTree(" "));
    assertNull(ContractJson.read(null, new TypeReference<Map<String, String>>() {
    }));
  }

  @Test
  void readShouldIgnoreUnknownFields() {
    Sample sample = ContractJson.read(
        "{\"name\":\"demo\",\"unknown\":123,\"optionalAbsent\":\"value\"}", Sample.class);

    assertEquals("demo", sample.getName());
    assertEquals("value", sample.getOptionalAbsent());
  }

  @Test
  void readShouldWrapParseError() {
    ContractJsonException exception = assertThrows(ContractJsonException.class,
        () -> ContractJson.read("{invalid", Sample.class));

    assertTrue(exception.getMessage().contains(Sample.class.getName()));
    assertThrows(ContractJsonException.class, () -> ContractJson.readMap("not-json"));
    assertThrows(ContractJsonException.class, () -> ContractJson.readList("{", Sample.class));
    assertThrows(ContractJsonException.class, () -> ContractJson.readTree("{"));
    assertThrows(ContractJsonException.class,
        () -> ContractJson.read("{", new TypeReference<Map<String, String>>() {
        }));
  }

  @Test
  void readMapShouldUseBigDecimalForFloat() {
    Map<String, Object> map = ContractJson.readMap("{\"amount\":1.5,\"count\":2}");

    assertTrue(map.get("amount") instanceof BigDecimal);
    assertEquals(new BigDecimal("1.5"), map.get("amount"));
    assertEquals(2, map.get("count"));
  }

  @Test
  void readListShouldKeepElementType() {
    List<Sample> samples = ContractJson.readList(
        "[{\"name\":\"a\"},{\"name\":\"b\"}]", Sample.class);

    assertEquals(2, samples.size());
    assertEquals("a", samples.get(0).getName());
    assertEquals("b", samples.get(1).getName());
  }

  @Test
  void readByTypeNameShouldResolveClassOrWrapError() {
    assertNull(ContractJson.read("{}", (String) null));
    assertNull(ContractJson.read("", Sample.class.getName()));

    Sample sample = ContractJson.read("{\"name\":\"typed\"}", Sample.class.getName());
    assertEquals("typed", sample.getName());

    ContractJsonException exception = assertThrows(ContractJsonException.class,
        () -> ContractJson.read("{}", "com.zj.contract.NotExistClass"));
    assertTrue(exception.getMessage().contains("can not find class"));
  }

  @Test
  void readByTypeReferenceShouldKeepGenericType() {
    Map<String, String> map = ContractJson.read("{\"k\":\"v\"}",
        new TypeReference<Map<String, String>>() {
        });

    assertEquals("v", map.get("k"));
  }

  @Test
  void readTreeShouldReturnJsonNode() {
    assertTrue(ContractJson.readTree("{\"a\":1}").get("a").asInt() == 1);
  }

  @Test
  void writeShouldOmitNullFieldsAndHandleNullObject() {
    Sample sample = new Sample();
    sample.setName("demo");
    sample.setTags(Arrays.asList("t1", "t2"));

    assertNull(ContractJson.write(null));

    String json = ContractJson.write(sample);
    assertTrue(json.contains("\"name\":\"demo\""));
    assertTrue(json.contains("\"tags\":[\"t1\",\"t2\"]"));
    assertFalse(json.contains("optionalAbsent"));
  }

  @Test
  void convertShouldConvertBetweenBeanAndMap() {
    Sample sample = new Sample();
    sample.setName("demo");

    Map<?, ?> map = ContractJson.convert(sample, Map.class);
    assertEquals("demo", map.get("name"));

    Sample converted = ContractJson.convert(map, Sample.class);
    assertEquals("demo", converted.getName());

    Map<String, String> typed = ContractJson.convert(
        ContractJson.readMap("{\"k\":\"v\"}"), new TypeReference<Map<String, String>>() {
        });
    assertEquals("v", typed.get("k"));
  }

  public static class Sample {

    private String name;

    private String optionalAbsent;

    private List<String> tags;

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }

    public String getOptionalAbsent() {
      return optionalAbsent;
    }

    public void setOptionalAbsent(String optionalAbsent) {
      this.optionalAbsent = optionalAbsent;
    }

    public List<String> getTags() {
      return tags;
    }

    public void setTags(List<String> tags) {
      this.tags = tags;
    }
  }
}
