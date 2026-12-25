package com.zj.plugin.loader;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 插件 SDK 模型测试：执行详情字段委托、请求参数收集与状态枚举编码。
 *
 * @author guyuelan
 */
public class ExecuteDetailVoTest {

  @Test
  void shouldInitializeDefaultContainers() {
    ExecuteDetailVo detail = new ExecuteDetailVo();

    assertNotNull(detail.getRequestTips());
    assertTrue(detail.getRequestTips().isEmpty());
    assertNotNull(detail.getResponseDetailVo());
    assertNull(detail.responseStatus());
    assertNull(detail.responseBody());
  }

  @Test
  void shouldDelegateStatusBodyAndErrorToResponseDetail() {
    ExecuteDetailVo detail = new ExecuteDetailVo();

    detail.setStatus(Boolean.TRUE);
    detail.setResBody("response-body");
    detail.setErrorMessage("none");

    assertEquals(Boolean.TRUE, detail.responseStatus());
    assertEquals("response-body", detail.responseBody());
    assertEquals(Boolean.TRUE, detail.getResponseDetailVo().getResponseStatus());
    assertEquals("response-body", detail.getResponseDetailVo().getResponseBody());
    assertEquals("none", detail.getResponseDetailVo().getErrorMessage());

    detail.setStatus(Boolean.FALSE);
    assertEquals(Boolean.FALSE, detail.responseStatus());
  }

  @Test
  void shouldCollectRequestTips() {
    ExecuteDetailVo detail = new ExecuteDetailVo();

    detail.addRequestInfo("url", "https://example.com");
    detail.addRequestInfo("timeout", 10);

    Map<String, Object> tips = detail.getRequestTips();
    assertEquals(2, tips.size());
    assertEquals("https://example.com", tips.get("url"));
    assertEquals(10, tips.get("timeout"));

    detail.addRequestInfo("url", "https://example.com/v2");
    assertEquals("https://example.com/v2", detail.getRequestTips().get("url"));

    Map<String, Object> replaced = new HashMap<>();
    replaced.put("key", "value");
    detail.setRequestTips(replaced);
    assertSame(replaced, detail.getRequestTips());
  }

  @Test
  void shouldSupportReplacingResponseDetail() {
    ExecuteDetailVo detail = new ExecuteDetailVo();
    ResponseDetailVo replacement = new ResponseDetailVo();
    replacement.setResponseStatus(Boolean.TRUE);
    replacement.setProcessStatus(ExecuteStatus.RUNNING.getType());
    replacement.setResponseBody(Collections.singletonMap("k", "v"));

    detail.setResponseDetailVo(replacement);

    assertSame(replacement, detail.getResponseDetailVo());
    assertEquals(Boolean.TRUE, detail.responseStatus());
    assertEquals(Collections.singletonMap("k", "v"), detail.responseBody());

    detail.setStatus(Boolean.FALSE);
    assertEquals(Boolean.FALSE, replacement.getResponseStatus());
  }

  @Test
  void executeStatusShouldExposeTypeCodes() {
    assertEquals(1, ExecuteStatus.SUCCESS.getType());
    assertEquals(2, ExecuteStatus.FAIL.getType());
    assertEquals(3, ExecuteStatus.TIMEOUT.getType());
    assertEquals(4, ExecuteStatus.RUNNING.getType());
    assertEquals(4, ExecuteStatus.values().length);
  }

  @Test
  void initDataShouldSupportConstructorAndSetters() {
    InitData defaultData = new InitData("default-value");
    assertEquals("default-value", defaultData.getData());
    assertNull(defaultData.getRange());
    assertNull(defaultData.getRangeType());

    InitData configured = new InitData();
    configured.setData("d");
    configured.setRange("1-10");
    configured.setRangeType(ParamValueType.Array.name());
    assertEquals("d", configured.getData());
    assertEquals("1-10", configured.getRange());
    assertEquals("Array", configured.getRangeType());
  }
}
