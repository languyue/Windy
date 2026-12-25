package com.zj.contract.model.pipeline;

import lombok.Data;

import java.util.List;
import java.util.Map;

/**
 * HTTP Action 的完整执行定义（v2 结构），对应 Action Studio 表单保存的 JSON。
 *
 * @author guyuelan
 */
@Data
public class ActionDefinition {

  /**
   * 绑定的调用环境Id，编排节点可通过 configDetail.paramList.envId 覆盖
   */
  private String envId;

  private RequestConfig request;

  /**
   * 编排参数定义
   */
  private List<InputDef> inputs;

  /**
   * 响应提取定义
   */
  private List<ExtractDef> extracts;

  /**
   * 结果断言定义
   */
  private List<AssertionDef> assertions;

  private Boolean scriptEnabled;

  private String script;

  @Data
  public static class RequestConfig {

    private String method;

    private String url;

    private String authType;

    private AuthConfig auth;

    private List<KeyValue> pathParams;

    private List<KeyValue> query;

    private List<KeyValue> headers;

    private String bodyType;

    private String bodyJson;

    private String bodyRaw;

    private List<FormField> formFields;

    private PollConfig poll;
  }

  @Data
  public static class AuthConfig {

    private String tokenRef;

    private String apiKeyIn;

    private String apiKeyName;

    private String apiKeyValue;

    private String username;

    private String passwordRef;

    private String oauthTokenUrl;

    private String oauthClientId;

    private String oauthClientSecret;

    private String oauthScope;

    private String akRef;

    private String skRef;

    private String signAlgorithm;
  }

  @Data
  public static class KeyValue {

    private String name;

    private String value;

    private String desc;

    private Boolean enabled;
  }

  @Data
  public static class FormField {

    private String name;

    private String type;

    private String value;

    private String desc;
  }

  @Data
  public static class PollConfig {

    private Boolean enabled;

    private String method;

    private String url;

    private Boolean reuseAuth;

    private String compareKey;

    private String valueType;

    private String operator;

    private String value;

    private Integer intervalSec;

    private Integer timeoutSec;

    private String backoff;

    private Boolean advanced;

    /**
     * 等待数据就绪：状态查询响应为 2xx 但判定字段缺失或值为 null 时，视为数据未就绪继续轮询，
     * 直到取到值或轮询超时；默认 false（保持原判定语义，直接结束轮询）
     */
    private Boolean waitForReady;
  }

  @Data
  public static class InputDef {

    private String key;

    private String label;

    private String valueType;

    private Boolean required;

    private Object defaultValue;

    private Boolean editable;

    private String origin;

    private List<String> editableAt;

    private List<String> sources;

    private String sourceText;

    private String optionsSource;

    private List<Map<String, Object>> options;

    private Map<String, Object> validation;

    private String placeholder;

    private String description;
  }

  @Data
  public static class ExtractDef {

    private String name;

    private String path;

    /**
     * 提取来源：trigger（主请求响应） / poll（轮询响应）
     */
    private String source;

    private String desc;

    private String sample;
  }

  @Data
  public static class AssertionDef {

    private String compareKey;

    private String description;

    private String valueType;

    private String operator;

    private String value;

    private Boolean showCompare;

    private Boolean required;

    private List<String> editableAt;

    public CompareParameter toCompareParameter() {
      CompareParameter parameter = new CompareParameter();
      parameter.setCompareKey(compareKey);
      parameter.setDescription(description);
      parameter.setValueType(valueType);
      parameter.setOperator(operator);
      parameter.setValue(value);
      parameter.setShowCompare(!Boolean.FALSE.equals(showCompare));
      return parameter;
    }
  }
}
