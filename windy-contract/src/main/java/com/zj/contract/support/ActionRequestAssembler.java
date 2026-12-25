package com.zj.contract.support;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.contract.model.pipeline.node.HttpContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.support.json.ContractJson;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Action v2 定义到运行期 HttpContext / RefreshContext 的组装器：
 * 合并调用环境变量、编排参数覆盖，注入鉴权头，构造请求体与轮询配置。
 *
 * @author guyuelan
 */
public final class ActionRequestAssembler {

  public static final String SOURCE_TRIGGER = "trigger";
  public static final String SOURCE_POLL = "poll";

  private static final String DEFAULT_METHOD = "POST";
  private static final String DEFAULT_QUERY_METHOD = "GET";
  private static final String DEFAULT_BODY_TYPE = "json";
  private static final int DEFAULT_POLL_INTERVAL_SECONDS = 5;
  private static final long DEFAULT_POLL_TIMEOUT_MS = 3600_000L;
  private static final String DEFAULT_BACKOFF = "fixed";
  private static final String BACKOFF_EXPONENTIAL = "exponential";

  private ActionRequestAssembler() {
  }

  /**
   * 组装结果：请求上下文与轮询上下文
   */
  public static class Assembled {

    private final HttpContext request;

    private final RefreshContext refresh;

    public Assembled(HttpContext request, RefreshContext refresh) {
      this.request = request;
      this.refresh = refresh;
    }

    public HttpContext getRequest() {
      return request;
    }

    public RefreshContext getRefresh() {
      return refresh;
    }
  }

  /**
   * 按 Action 定义组装运行期上下文。
   *
   * @param definition    Action v2 定义
   * @param overrideParams 编排节点覆盖参数（configDetail.paramList），非空值覆盖默认值
   * @param envValues     调用环境变量明文（敏感变量已由调用方解密）
   * @param oauthToken    oauth2 场景下预先换取到的 access_token，可空
   */
  public static Assembled assemble(ActionDefinition definition, Map<String, Object> overrideParams,
      Map<String, String> envValues, String oauthToken) {
    ActionDefinition def = Objects.isNull(definition) ? new ActionDefinition() : definition;
    Map<String, Object> variables = resolveVariables(def, overrideParams, envValues);
    ActionDefinition.RequestConfig requestConfig = Optional.ofNullable(def.getRequest())
        .orElseGet(ActionDefinition.RequestConfig::new);
    HttpContext request = buildHttpContext(def, requestConfig, variables, oauthToken);
    RefreshContext refresh = buildRefreshContext(def, requestConfig, variables, request);
    return new Assembled(request, refresh);
  }

  /**
   * 合并变量：调用环境变量 → 编排参数默认值 → Path/Query 默认值 → envId → 节点覆盖参数
   */
  public static Map<String, Object> resolveVariables(ActionDefinition definition,
      Map<String, Object> overrideParams, Map<String, String> envValues) {
    Map<String, Object> variables = new LinkedHashMap<>();
    if (Objects.nonNull(envValues)) {
      envValues.forEach((key, value) -> {
        if (isNotBlank(key) && Objects.nonNull(value)) {
          variables.put(key.trim(), value);
        }
      });
    }
    ActionDefinition def = Objects.isNull(definition) ? new ActionDefinition() : definition;
    if (Objects.nonNull(def.getInputs())) {
      for (ActionDefinition.InputDef input : def.getInputs()) {
        if (Objects.isNull(input) || isBlank(input.getKey())
            || Objects.isNull(input.getDefaultValue())) {
          continue;
        }
        String key = input.getKey().trim();
        if (variables.containsKey(key)) {
          continue;
        }
        Object defaultValue = input.getDefaultValue();
        variables.put(key, defaultValue instanceof String
            ? PlaceholderResolver.resolve((String) defaultValue, variables) : defaultValue);
      }
    }
    ActionDefinition.RequestConfig request = def.getRequest();
    if (Objects.nonNull(request)) {
      addDefaultVariables(variables, request.getPathParams());
      if (Objects.nonNull(request.getQuery())) {
        List<ActionDefinition.KeyValue> enabledQuery = new ArrayList<>();
        for (ActionDefinition.KeyValue kv : request.getQuery()) {
          if (Objects.nonNull(kv) && !Boolean.FALSE.equals(kv.getEnabled())) {
            enabledQuery.add(kv);
          }
        }
        addDefaultVariables(variables, enabledQuery);
      }
    }
    if (isNotBlank(def.getEnvId()) && !variables.containsKey("envId")) {
      variables.put("envId", def.getEnvId());
    }
    if (Objects.nonNull(overrideParams)) {
      overrideParams.forEach((key, value) -> {
        if (isNotBlank(key) && Objects.nonNull(value)) {
          variables.put(key.trim(), value);
        }
      });
    }
    return variables;
  }

  private static void addDefaultVariables(Map<String, Object> variables,
      List<ActionDefinition.KeyValue> keyValues) {
    if (Objects.isNull(keyValues)) {
      return;
    }
    for (ActionDefinition.KeyValue kv : keyValues) {
      if (Objects.isNull(kv) || isBlank(kv.getName()) || Objects.isNull(kv.getValue())) {
        continue;
      }
      String key = kv.getName().trim();
      if (!variables.containsKey(key)) {
        variables.put(key, PlaceholderResolver.resolve(kv.getValue(), variables));
      }
    }
  }

  private static HttpContext buildHttpContext(ActionDefinition def,
      ActionDefinition.RequestConfig request, Map<String, Object> variables, String oauthToken) {
    String method = isBlank(request.getMethod()) ? DEFAULT_METHOD
        : request.getMethod().trim().toUpperCase(Locale.ROOT);
    String bodyType = isBlank(request.getBodyType()) ? DEFAULT_BODY_TYPE : request.getBodyType().trim();
    String authType = isBlank(request.getAuthType()) ? "none"
        : request.getAuthType().trim().toLowerCase(Locale.ROOT);
    ActionDefinition.AuthConfig auth = Optional.ofNullable(request.getAuth())
        .orElseGet(ActionDefinition.AuthConfig::new);

    String url = PlaceholderResolver.resolve(request.getUrl(), variables);
    url = appendQueryParams(url, request.getQuery(), variables);
    if ("apikey".equals(authType) && "query".equalsIgnoreCase(
        defaultIfBlank(auth.getApiKeyIn(), "header"))) {
      String apiKeyName = PlaceholderResolver.resolve(
          defaultIfBlank(auth.getApiKeyName(), "api_key"), variables);
      String apiKeyValue = PlaceholderResolver.resolve(auth.getApiKeyValue(), variables);
      url = appendParam(url, apiKeyName, apiKeyValue);
    }

    Map<String, String> headers = new LinkedHashMap<>();
    if (Objects.nonNull(request.getHeaders())) {
      for (ActionDefinition.KeyValue kv : request.getHeaders()) {
        if (Objects.isNull(kv) || Boolean.FALSE.equals(kv.getEnabled()) || isBlank(kv.getName())) {
          continue;
        }
        headers.put(kv.getName().trim(),
            defaultString(PlaceholderResolver.resolve(kv.getValue(), variables)));
      }
    }
    injectAuth(authType, auth, method, url, variables, oauthToken, headers);

    Map<String, Object> body = null;
    String rawBody = null;
    if ("json".equalsIgnoreCase(bodyType)) {
      String bodyJson = request.getBodyJson();
      if (isNotBlank(bodyJson)) {
        try {
          Map<String, Object> parsed = ContractJson.readMap(bodyJson);
          if (Objects.nonNull(parsed)) {
            body = asMap(PlaceholderResolver.resolveObject(parsed, variables));
          } else {
            rawBody = PlaceholderResolver.resolve(bodyJson, variables);
          }
        } catch (RuntimeException e) {
          rawBody = PlaceholderResolver.resolve(bodyJson, variables);
        }
      }
    } else if ("raw".equalsIgnoreCase(bodyType)) {
      rawBody = PlaceholderResolver.resolve(request.getBodyRaw(), variables);
    } else if ("form-data".equalsIgnoreCase(bodyType)
        || "x-www-form-urlencoded".equalsIgnoreCase(bodyType)) {
      body = new LinkedHashMap<>();
      if (Objects.nonNull(request.getFormFields())) {
        for (ActionDefinition.FormField field : request.getFormFields()) {
          if (Objects.isNull(field) || isBlank(field.getName())) {
            continue;
          }
          body.put(field.getName().trim(),
              PlaceholderResolver.resolve(field.getValue(), variables));
        }
      }
    }

    return HttpContext.builder()
        .url(url)
        .method(method)
        .headers(headers)
        .bodyType(bodyType)
        .body(body)
        .rawBody(rawBody)
        .params(variables)
        .injectRecordId(Boolean.FALSE)
        .extracts(filterExtracts(def.getExtracts(), SOURCE_TRIGGER))
        .script(Boolean.TRUE.equals(def.getScriptEnabled()) ? def.getScript() : null)
        .build();
  }

  private static void injectAuth(String authType, ActionDefinition.AuthConfig auth, String method,
      String url, Map<String, Object> variables, String oauthToken, Map<String, String> headers) {
    if ("bearer".equals(authType)) {
      String token = PlaceholderResolver.resolve(auth.getTokenRef(), variables);
      if (isNotBlank(token)) {
        headers.put("Authorization", "Bearer " + token);
      }
    } else if ("apikey".equals(authType)) {
      if (!"query".equalsIgnoreCase(defaultIfBlank(auth.getApiKeyIn(), "header"))) {
        String name = PlaceholderResolver.resolve(
            defaultIfBlank(auth.getApiKeyName(), "X-API-Key"), variables);
        String value = PlaceholderResolver.resolve(auth.getApiKeyValue(), variables);
        headers.put(name, defaultString(value));
      }
    } else if ("basic".equals(authType)) {
      String username = defaultString(PlaceholderResolver.resolve(auth.getUsername(), variables));
      String password = defaultString(
          PlaceholderResolver.resolve(auth.getPasswordRef(), variables));
      String token = Base64.getEncoder()
          .encodeToString((username + ":" + password).getBytes(StandardCharsets.UTF_8));
      headers.put("Authorization", "Basic " + token);
    } else if ("oauth2".equals(authType)) {
      if (isNotBlank(oauthToken)) {
        headers.put("Authorization", "Bearer " + oauthToken);
      }
    } else if ("aksk".equals(authType)) {
      String ak = defaultString(PlaceholderResolver.resolve(auth.getAkRef(), variables));
      String sk = defaultString(PlaceholderResolver.resolve(auth.getSkRef(), variables));
      String algorithm = defaultIfBlank(auth.getSignAlgorithm(), "HMAC-SHA256");
      String timestamp = String.valueOf(System.currentTimeMillis() / 1000);
      String canonical = method + "\n" + defaultString(url) + "\n" + timestamp;
      String signature = sign(algorithm, sk, canonical);
      headers.put("X-Sign-Timestamp", timestamp);
      headers.put("Authorization", algorithm + " Credential=" + ak + ", Signature=" + signature);
    }
  }

  private static RefreshContext buildRefreshContext(ActionDefinition def,
      ActionDefinition.RequestConfig request, Map<String, Object> variables, HttpContext requestContext) {
    RefreshContext refresh = new RefreshContext();
    refresh.setExtracts(filterExtracts(def.getExtracts(), SOURCE_POLL));
    ActionDefinition.PollConfig poll = request.getPoll();
    if (Objects.isNull(poll) || !Boolean.TRUE.equals(poll.getEnabled())) {
      return refresh;
    }
    refresh.setUrl(PlaceholderResolver.resolve(poll.getUrl(), variables));
    refresh.setMethod(isBlank(poll.getMethod()) ? DEFAULT_QUERY_METHOD
        : poll.getMethod().trim().toUpperCase(Locale.ROOT));
    refresh.setBodyType(DEFAULT_BODY_TYPE);
    refresh.setHeaders(Boolean.FALSE.equals(poll.getReuseAuth())
        ? new LinkedHashMap<>()
        : new LinkedHashMap<>(requestContext.getHeaders()));

    CompareParameter loopExpression = new CompareParameter();
    loopExpression.setCompareKey(poll.getCompareKey());
    loopExpression.setDescription("轮询条件");
    loopExpression.setValueType(poll.getValueType());
    loopExpression.setOperator(poll.getOperator());
    loopExpression.setValue(PlaceholderResolver.resolve(poll.getValue(), variables));
    loopExpression.setShowCompare(true);
    refresh.setLoopExpression(loopExpression);
    refresh.setLoopWaitReady(Boolean.TRUE.equals(poll.getWaitForReady()));

    boolean advanced = Boolean.TRUE.equals(poll.getAdvanced());
    if (advanced) {
      int interval = Objects.nonNull(poll.getIntervalSec()) && poll.getIntervalSec() > 0
          ? poll.getIntervalSec() : DEFAULT_POLL_INTERVAL_SECONDS;
      long timeoutMs = Objects.nonNull(poll.getTimeoutSec()) && poll.getTimeoutSec() > 0
          ? poll.getTimeoutSec() * 1000L : DEFAULT_POLL_TIMEOUT_MS;
      String backoff = BACKOFF_EXPONENTIAL.equalsIgnoreCase(
          defaultIfBlank(poll.getBackoff(), DEFAULT_BACKOFF))
          ? BACKOFF_EXPONENTIAL : DEFAULT_BACKOFF;
      refresh.setPollIntervalSeconds(interval);
      refresh.setPollTimeoutMs(timeoutMs);
      refresh.setPollBackoff(backoff);
    } else {
      refresh.setPollIntervalSeconds(DEFAULT_POLL_INTERVAL_SECONDS);
      refresh.setPollTimeoutMs(DEFAULT_POLL_TIMEOUT_MS);
      refresh.setPollBackoff(DEFAULT_BACKOFF);
    }
    return refresh;
  }

  private static List<ActionDefinition.ExtractDef> filterExtracts(
      List<ActionDefinition.ExtractDef> extracts, String source) {
    List<ActionDefinition.ExtractDef> result = new ArrayList<>();
    if (Objects.isNull(extracts)) {
      return result;
    }
    for (ActionDefinition.ExtractDef extract : extracts) {
      if (Objects.isNull(extract) || isBlank(extract.getName()) || isBlank(extract.getPath())) {
        continue;
      }
      String itemSource = isBlank(extract.getSource()) ? SOURCE_TRIGGER : extract.getSource().trim();
      if (source.equals(itemSource)) {
        result.add(extract);
      }
    }
    return result;
  }

  private static String appendQueryParams(String url, List<ActionDefinition.KeyValue> queryParams,
      Map<String, Object> variables) {
    String result = defaultString(url);
    if (Objects.isNull(queryParams)) {
      return result;
    }
    for (ActionDefinition.KeyValue kv : queryParams) {
      if (Objects.isNull(kv) || Boolean.FALSE.equals(kv.getEnabled()) || isBlank(kv.getName())) {
        continue;
      }
      String name = PlaceholderResolver.resolve(kv.getName().trim(), variables);
      String value = PlaceholderResolver.resolve(defaultString(kv.getValue()), variables);
      result = appendParam(result, name, value);
    }
    return result;
  }

  private static String appendParam(String url, String name, String value) {
    if (isBlank(name)) {
      return url;
    }
    String pair = encode(name) + "=" + encode(defaultString(value));
    String base = defaultString(url);
    if (!base.contains("?")) {
      return base + "?" + pair;
    }
    if (base.endsWith("?") || base.endsWith("&")) {
      return base + pair;
    }
    return base + "&" + pair;
  }

  private static String encode(String value) {
    if (Objects.isNull(value)) {
      return "";
    }
    try {
      return URLEncoder.encode(value, "UTF-8");
    } catch (UnsupportedEncodingException e) {
      return value;
    }
  }

  private static String sign(String algorithm, String secret, String content) {
    if (isBlank(secret)) {
      return "";
    }
    String javaAlgorithm = toHmacAlgorithm(algorithm);
    try {
      Mac mac = Mac.getInstance(javaAlgorithm);
      mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), javaAlgorithm));
      byte[] digest = mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
      StringBuilder builder = new StringBuilder(digest.length * 2);
      for (byte item : digest) {
        builder.append(String.format("%02x", item));
      }
      return builder.toString();
    } catch (Exception e) {
      return "";
    }
  }

  private static String toHmacAlgorithm(String algorithm) {
    String normalized = defaultIfBlank(algorithm, "HMAC-SHA256").trim()
        .toUpperCase(Locale.ROOT).replace("-", "");
    if (normalized.startsWith("HMAC")) {
      return "Hmac" + normalized.substring(4);
    }
    return "HmacSHA256";
  }

  private static Map<String, Object> asMap(Object value) {
    if (!(value instanceof Map)) {
      return null;
    }
    Map<String, Object> result = new LinkedHashMap<>();
    ((Map<?, ?>) value).forEach((key, item) -> result.put(String.valueOf(key), item));
    return result;
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }

  private static boolean isNotBlank(String value) {
    return !isBlank(value);
  }

  private static String defaultString(String value) {
    return Objects.isNull(value) ? "" : value;
  }

  private static String defaultIfBlank(String value, String fallback) {
    return isBlank(value) ? fallback : value;
  }
}
