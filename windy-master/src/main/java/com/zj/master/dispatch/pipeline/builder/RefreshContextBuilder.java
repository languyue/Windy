package com.zj.master.dispatch.pipeline.builder;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.support.ActionRequestAssembler;
import com.zj.contract.support.ParamValueCaster;
import com.zj.domain.entity.bo.pipeline.ActionParam;
import com.zj.domain.entity.bo.pipeline.HttpQueryConfig;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.master.entity.vo.ActionDetail;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.collections4.MapUtils;
import org.apache.commons.lang.StringUtils;
import org.apache.commons.lang.text.StrSubstitutor;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/8
 */
@Slf4j
public class RefreshContextBuilder {

  private static final String DEFAULT_QUERY_METHOD = "GET";
  private static final String DEFAULT_BODY_TYPE = "json";

  public static RefreshContext createContext(ActionDetail actionDetail) {
    PipelineActionBO action = actionDetail.getAction();
    if (Objects.equals(action.getExecuteType(), ExecuteType.TEST.name())) {
      log.info("handle test context function type={}", action.getExecuteType());
      return buildTestContext(actionDetail);
    }
    return buildDefaultContext(actionDetail);
  }

  private static RefreshContext buildDefaultContext(ActionDetail actionDetail) {
    PipelineActionBO action = actionDetail.getAction();
    ConfigDetail configDetail = actionDetail.getConfigDetail();
    ActionDefinition definition = action.getDefinition();
    if (Objects.nonNull(definition)) {
      return buildDefinitionContext(actionDetail, definition, configDetail);
    }
    HttpQueryConfig queryConfig = action.getQueryConfig();
    String url = action.getQueryUrl();
    Map<String, String> headers = new LinkedHashMap<>();
    Optional.ofNullable(action.getHeaders()).ifPresent(headers::putAll);
    String method = DEFAULT_QUERY_METHOD;
    String bodyType = DEFAULT_BODY_TYPE;
    Map<String, Object> body = new LinkedHashMap<>();
    if (Objects.nonNull(queryConfig)) {
      if (StringUtils.isNotBlank(queryConfig.getMethod())) {
        method = queryConfig.getMethod().trim().toUpperCase();
      }
      if (StringUtils.isNotBlank(queryConfig.getBodyType())) {
        bodyType = queryConfig.getBodyType().trim();
      }
      List<ActionParam> paramList = queryConfig.getParamList();
      if (CollectionUtils.isNotEmpty(paramList)) {
        Map<String, Object> resolvedParams = resolveQueryParams(paramList);
        Map<String, String> headerParams = toStringMap(
            getParamsByPosition(paramList, "Header", resolvedParams));
        headerParams.forEach((name, value) -> {
          if (StringUtils.isNotBlank(name) && Objects.nonNull(value)) {
            headers.put(name, value);
          }
        });
        url = warpPathParam(url, paramList, resolvedParams);
        url = exchangeRequestUrl(url, paramList, resolvedParams);
        body = getParamsByPosition(paramList, "Body", resolvedParams);
      }
    }
    return RefreshContext.builder().url(url).method(method).bodyType(bodyType).body(body)
        .compareConfig(configDetail.getCompareInfo()).loopExpression(action.getLoopExpression())
        .headers(headers).build();
  }

  /**
   * v2 定义：由组装器生成轮询上下文（地址/请求方式/鉴权头/轮询条件/高级轮询配置），断言优先取定义中的 assertions
   */
  private static RefreshContext buildDefinitionContext(ActionDetail actionDetail,
      ActionDefinition definition, ConfigDetail configDetail) {
    Map<String, Object> overrideParams = Optional.ofNullable(configDetail)
        .map(ConfigDetail::getParamList).orElseGet(LinkedHashMap::new);
    ActionRequestAssembler.Assembled assembled = ActionRequestAssembler.assemble(definition,
        overrideParams, actionDetail.getEnvValues(), actionDetail.getOauthToken());
    RefreshContext refreshContext = assembled.getRefresh();
    refreshContext.setCompareConfig(resolveCompareConfig(definition, configDetail));
    return refreshContext;
  }

  private static List<CompareParameter> resolveCompareConfig(ActionDefinition definition,
      ConfigDetail configDetail) {
    List<CompareParameter> compareConfig = new ArrayList<>();
    if (Objects.nonNull(definition.getAssertions())) {
      for (ActionDefinition.AssertionDef assertion : definition.getAssertions()) {
        if (Objects.nonNull(assertion) && StringUtils.isNotBlank(assertion.getCompareKey())) {
          compareConfig.add(assertion.toCompareParameter());
        }
      }
    }
    if (compareConfig.isEmpty() && Objects.nonNull(configDetail)
        && CollectionUtils.isNotEmpty(configDetail.getCompareInfo())) {
      compareConfig.addAll(configDetail.getCompareInfo());
    }
    return compareConfig;
  }

  private static RefreshContext buildTestContext(ActionDetail actionDetail) {
    ConfigDetail configDetail = actionDetail.getConfigDetail();
    return RefreshContext.builder().compareConfig(configDetail.getCompareInfo())
        .headers(actionDetail.getAction().getHeaders()).build();
  }

  /**
   * 查询参数只取配置的默认值，按声明类型一次性还原，与触发请求的参数解析规则保持一致
   */
  private static Map<String, Object> resolveQueryParams(List<ActionParam> paramList) {
    Map<String, Object> params = new LinkedHashMap<>();
    for (ActionParam param : paramList) {
      if (Objects.isNull(param) || StringUtils.isBlank(param.getName())) {
        continue;
      }
      Object value = ParamValueCaster.cast(param.getValue(), param.getType());
      param.setValue(value);
      params.put(param.getName(), value);
    }
    return params;
  }

  private static String warpPathParam(String url, List<ActionParam> paramList,
      Map<String, Object> resolvedParams) {
    Map<String, String> pathParams = toStringMap(
        getParamsByPosition(paramList, "Path", resolvedParams));
    if (MapUtils.isEmpty(pathParams)) {
      return url;
    }
    return new StrSubstitutor(pathParams).replace(url);
  }

  private static String exchangeRequestUrl(String url, List<ActionParam> paramList,
      Map<String, Object> resolvedParams) {
    Map<String, String> queryParams = toStringMap(
        getParamsByPosition(paramList, "Query", resolvedParams));
    if (MapUtils.isEmpty(queryParams)) {
      return url;
    }
    String queryLine = queryParams.entrySet().stream()
        .map(param -> encodeQueryPart(param.getKey()) + "=" + encodeQueryPart(param.getValue()))
        .collect(Collectors.joining("&"));
    String baseUrl = StringUtils.defaultString(url);
    if (!baseUrl.contains("?")) {
      return baseUrl + "?" + queryLine;
    }
    if (baseUrl.endsWith("?") || baseUrl.endsWith("&")) {
      return baseUrl + queryLine;
    }
    return baseUrl + "&" + queryLine;
  }

  private static Map<String, Object> getParamsByPosition(List<ActionParam> paramList, String position,
      Map<String, Object> resolvedParams) {
    Map<String, Object> params = new LinkedHashMap<>();
    paramList.stream()
        .filter(param -> Objects.nonNull(param) && Objects.equals(position, param.getPosition()))
        .filter(param -> StringUtils.isNotBlank(param.getName()))
        .forEach(param -> params.put(param.getName(), resolvedParams.get(param.getName())));
    return params;
  }

  private static Map<String, String> toStringMap(Map<String, Object> params) {
    Map<String, String> textParams = new LinkedHashMap<>();
    params.forEach((name, value) -> textParams.put(name, Objects.isNull(value) ? null : String.valueOf(value)));
    return textParams;
  }

  private static String encodeQueryPart(String value) {
    if (Objects.isNull(value)) {
      return "";
    }
    try {
      return URLEncoder.encode(value, "UTF-8");
    } catch (UnsupportedEncodingException e) {
      return value;
    }
  }
}
