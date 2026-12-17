package com.zj.client.handler.feature.executor.invoker.invoke;

import com.alibaba.fastjson.JSON;
import com.zj.client.handler.feature.ability.http.HttpFeature;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.Position;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.client.utils.ExceptionUtils;
import com.zj.common.enums.InvokerType;
import com.zj.plugin.loader.ExecuteDetailVo;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import lombok.extern.slf4j.Slf4j;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * @author guyuelan
 * @since 2023/5/25
 */
@Slf4j
@Component
public class HttpInvoker implements IExecuteInvoker {

  private final OkHttpClient okHttpClient = new OkHttpClient.Builder().build();

  @Override
  public InvokerType type() {
    return InvokerType.HTTP;
  }

  @Override
  public Object invoke(ExecutorUnit executorUnit, FeatureExecuteContext featureExecuteContext) {
    log.info("get execute unit name={} service={} method={} paramSize={}", executorUnit.getName(),
        executorUnit.getService(), executorUnit.getMethod(), executorUnit.getParams().size());
    String url = executorUnit.getService();
    String method = executorUnit.getMethod();
    Map<String, Object> bodyMap = getParamsMap(executorUnit);
    String body = Optional.of(bodyMap).filter(map -> !map.isEmpty()).map(JSON::toJSONString).orElse("");
    Map<String, String> headers = Optional.ofNullable(executorUnit.getHeaders()).orElse(new HashMap<>());
    Request request = HttpFeature.requestFactory(url, method, headers, body);

    //执行并记录状态数据
    ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
    saveRequestInfo(executeDetailVo, url, method,body,headers);
    try (Response response = okHttpClient.newCall(request).execute()) {
      if (Objects.nonNull(response.body())){
        String string = response.body().string();
        try {
          executeDetailVo.setResBody(JSON.parse(string));
        } catch (Exception e) {
          executeDetailVo.setResBody(string);
          log.info("parse http response error", e);
        }
      }
      executeDetailVo.setStatus(response.code() == HttpStatus.OK.value());
    } catch (Exception e) {
      executeDetailVo.setErrorMessage(ExceptionUtils.getSimplifyError(e));
    }
    return executeDetailVo;
  }

  private void saveRequestInfo(ExecuteDetailVo executeDetailVo, String url, String method, String body, Map<String, String> headers) {
    executeDetailVo.addRequestInfo("Url", url);
    executeDetailVo.addRequestInfo("Http Method", method);
    executeDetailVo.addRequestInfo("header", headers);
    executeDetailVo.addRequestInfo("body", body);
  }

  private static Map<String, Object> getParamsMap(ExecutorUnit executorUnit) {
    Map<String, Object> paramsMap = new HashMap<>();
    executorUnit.getParams().stream()
            .filter(param -> Position.isBodyPosition(param.getPosition()))
            .forEach(param -> paramsMap.put(param.getParamKey(), param.getValue()));
    return paramsMap;
  }
}
