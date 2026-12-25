package com.zj.client.handler.feature.executor.invoker.invoke;

import com.zj.client.handler.feature.executor.interceptor.VariableInterceptor;
import com.zj.client.handler.feature.executor.invoker.loader.PluginManager;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.plugin.loader.Feature;
import com.zj.plugin.loader.FeatureDefine;
import com.zj.plugin.loader.ParameterDefine;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 关联模版调用参数映射回归：headers 参数键必须与模版声明保持一致
 *
 * @author guyuelan
 */
public class RelateTemplateInvokerTest {

  @Test
  void headersShouldBeMappedFromExecutorUnit() {
    MethodInvoke methodInvoke = new MethodInvoke(new PluginManager(null) {
      @Override
      public synchronized List<Feature> loadPlugins() {
        return Collections.emptyList();
      }
    });
    RelateTemplateInvoker invoker = new RelateTemplateInvoker(methodInvoke,
        new VariableInterceptor(Collections.emptyList()));

    Map<String, String> headers = new HashMap<>();
    headers.put("X-Token", "windy");
    ExecutorUnit executorUnit = new ExecutorUnit();
    executorUnit.setService("http://127.0.0.1/test");
    executorUnit.setMethod("POST");
    executorUnit.setHeaders(headers);
    executorUnit.setParams(new ArrayList<>());

    ExecutorUnit relatedTemplate = new ExecutorUnit();
    relatedTemplate.setService(EchoHttpTarget.class.getName());
    relatedTemplate.setMethod("request");
    relatedTemplate.setParams(new ArrayList<>(Arrays.asList(
        param("url", "String"), param("method", "String"), param("headers", "Map"),
        param("body", "String"))));
    executorUnit.setRelatedTemplate(relatedTemplate);

    Object result = invoker.invoke(executorUnit, new FeatureExecuteContext());

    assertEquals("http://127.0.0.1/test|POST|{X-Token=windy}", result);
  }

  private static ParameterDefine param(String key, String type) {
    ParameterDefine define = new ParameterDefine();
    define.setParamKey(key);
    define.setType(type);
    return define;
  }

  public static class EchoHttpTarget implements Feature {

    public String request(String url, String method, Map<String, String> headers, String body) {
      return url + "|" + method + "|" + headers;
    }

    @Override
    public List<FeatureDefine> scanFeatureDefines() {
      return Collections.emptyList();
    }
  }
}
