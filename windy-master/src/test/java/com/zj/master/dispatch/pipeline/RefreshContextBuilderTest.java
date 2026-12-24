package com.zj.master.dispatch.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.domain.entity.bo.pipeline.ActionParam;
import com.zj.domain.entity.bo.pipeline.HttpQueryConfig;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.master.dispatch.pipeline.builder.RefreshContextBuilder;
import com.zj.master.entity.vo.ActionDetail;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

public class RefreshContextBuilderTest {

  @Test
  void defaultQueryContextShouldKeepLegacyGetBehavior() {
    PipelineActionBO action = baseAction("https://api.example.com/status");
    RefreshContext context = RefreshContextBuilder.createContext(
        new ActionDetail(new ConfigDetail(), action));

    assertEquals("GET", context.getMethod());
    assertEquals("json", context.getBodyType());
    assertEquals("https://api.example.com/status", context.getUrl());
    assertEquals("abc", context.getHeaders().get("X-Token"));
    assertTrue(context.getBody().isEmpty());
  }

  @Test
  void queryConfigShouldAssembleMethodParamsAndBody() {
    PipelineActionBO action = baseAction("https://api.example.com/jobs/${jobId}/status");
    HttpQueryConfig queryConfig = new HttpQueryConfig();
    queryConfig.setMethod("post");
    queryConfig.setBodyType("json");
    queryConfig.setParamList(Arrays.asList(
        param("jobId", "Path", "String", "J-1"),
        param("verbose", "Query", "Boolean", "true"),
        param("X-Trace", "Header", "String", "trace-1"),
        param("retry", "Body", "Integer", "3")));
    action.setQueryConfig(queryConfig);

    RefreshContext context = RefreshContextBuilder.createContext(
        new ActionDetail(new ConfigDetail(), action));

    assertEquals("POST", context.getMethod());
    assertEquals("json", context.getBodyType());
    assertEquals("https://api.example.com/jobs/J-1/status?verbose=true", context.getUrl());
    assertEquals("abc", context.getHeaders().get("X-Token"));
    assertEquals("trace-1", context.getHeaders().get("X-Trace"));
    assertEquals(3, ((Number) context.getBody().get("retry")).intValue());
  }

  @Test
  void queryConfigWithoutMethodShouldDefaultToGetAndAppendToExistingQuery() {
    PipelineActionBO action = baseAction("https://api.example.com/status?a=1");
    HttpQueryConfig queryConfig = new HttpQueryConfig();
    queryConfig.setParamList(
        Collections.singletonList(param("page", "Query", "Integer", "2")));
    action.setQueryConfig(queryConfig);

    RefreshContext context = RefreshContextBuilder.createContext(
        new ActionDetail(new ConfigDetail(), action));

    assertEquals("GET", context.getMethod());
    assertEquals("https://api.example.com/status?a=1&page=2", context.getUrl());
  }

  private static PipelineActionBO baseAction(String queryUrl) {
    PipelineActionBO action = new PipelineActionBO();
    action.setExecuteType("HTTP");
    action.setQueryUrl(queryUrl);
    Map<String, String> headers = new HashMap<>();
    headers.put("X-Token", "abc");
    action.setHeaders(headers);
    return action;
  }

  private static ActionParam param(String name, String position, String type, String value) {
    ActionParam param = new ActionParam();
    param.setName(name);
    param.setPosition(position);
    param.setType(type);
    param.setValue(value);
    return param;
  }
}
