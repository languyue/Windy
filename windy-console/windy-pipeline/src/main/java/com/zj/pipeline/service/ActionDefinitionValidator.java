package com.zj.pipeline.service;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.repository.pipeline.IActionEnvQueryRepository;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Action v2 定义校验：环境存在性、变量引用合法性、命名冲突与轮询/断言配置完整性。
 *
 * @author guyuelan
 */
@Component
public class ActionDefinitionValidator {

  private static final Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$");

  private static final Pattern PLACEHOLDER_FULL = Pattern.compile(
      "^\\$\\{([A-Za-z_][A-Za-z0-9_.]*)}$");

  private static final Pattern PLACEHOLDER = Pattern.compile(
      "\\$\\{([A-Za-z_][A-Za-z0-9_.]*)}");

  private static final Set<String> ALLOWED_METHODS = new HashSet<>(Arrays.asList(
      "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS"));

  private static final Set<String> ALLOWED_AUTH_TYPES = new HashSet<>(Arrays.asList(
      "none", "bearer", "apikey", "basic", "oauth2", "aksk"));

  private static final Set<String> ALLOWED_API_KEY_IN = new HashSet<>(Arrays.asList(
      "header", "query"));

  private static final Set<String> ALLOWED_OPERATORS = new HashSet<>(Arrays.asList(
      "equal", "not_equal", "not_null", "array_item_match", "none_item_match", "enum_match",
      "json_equal", "json_list_equal", "=", ">", ">=", "<", "<="));

  private static final Set<String> ALLOWED_BACKOFF = new HashSet<>(Arrays.asList(
      "fixed", "exponential"));

  private static final Set<String> ALLOWED_SIGN_ALGORITHMS = new HashSet<>(Arrays.asList(
      "HMAC-SHA256", "HMAC-SHA1", "HMAC-SHA384", "HMAC-SHA512", "HMAC-MD5"));

  private static final Set<String> ALLOWED_EXTRACT_SOURCES = new HashSet<>(Arrays.asList(
      "trigger", "poll"));

  private final IActionEnvQueryRepository envQueryRepository;

  public ActionDefinitionValidator(IActionEnvQueryRepository envQueryRepository) {
    this.envQueryRepository = envQueryRepository;
  }

  /**
   * 校验定义并返回绑定的调用环境变量列表。
   */
  public List<ActionEnvVarBO> validate(ActionDefinition definition) {
    if (Objects.isNull(definition)) {
      throw invalid("定义不能为空");
    }
    if (isBlank(definition.getEnvId())) {
      throw invalid("调用环境不能为空");
    }
    String envId = definition.getEnvId().trim();
    ActionEnvBO env = envQueryRepository.getEnv(envId);
    if (Objects.isNull(env)) {
      throw new ApiException(ErrorCode.ACTION_ENV_NOT_FOUND);
    }
    List<ActionEnvVarBO> envVars = envQueryRepository.getVariables(envId);
    if (Objects.isNull(envVars)) {
      envVars = Collections.emptyList();
    }
    Map<String, ActionEnvVarBO> envVarMap = new LinkedHashMap<>();
    for (ActionEnvVarBO var : envVars) {
      if (Objects.nonNull(var) && isNotBlank(var.getVarKey())) {
        envVarMap.put(var.getVarKey().trim(), var);
      }
    }
    ActionDefinition.RequestConfig request = definition.getRequest();
    if (Objects.isNull(request)) {
      throw invalid("请求配置不能为空");
    }
    validateRequest(request, envVarMap);
    Set<String> inputKeys = validateInputs(definition, envVarMap);
    validateExtracts(definition, envVarMap, inputKeys);
    validateAssertions(definition);
    return envVars;
  }

  private void validateRequest(ActionDefinition.RequestConfig request,
      Map<String, ActionEnvVarBO> envVarMap) {
    String method = isBlank(request.getMethod()) ? "" : request.getMethod().trim().toUpperCase(Locale.ROOT);
    if (method.isEmpty()) {
      throw invalid("请求方式不能为空");
    }
    if (!ALLOWED_METHODS.contains(method)) {
      throw invalid("不支持的请求方式：" + request.getMethod());
    }
    if (isBlank(request.getUrl())) {
      throw invalid("请求地址不能为空");
    }
    validateAuth(request, envVarMap);
    validateKeyValues("Path 参数", request.getPathParams());
    validateKeyValues("Query 参数", request.getQuery());
    validateKeyValues("请求头", request.getHeaders());
    validateFormFields(request.getFormFields());
    validatePoll(request.getPoll());
  }

  private void validateAuth(ActionDefinition.RequestConfig request,
      Map<String, ActionEnvVarBO> envVarMap) {
    String authType = isBlank(request.getAuthType()) ? "none"
        : request.getAuthType().trim().toLowerCase(Locale.ROOT);
    if (!ALLOWED_AUTH_TYPES.contains(authType)) {
      throw invalid("不支持的鉴权方式：" + request.getAuthType());
    }
    if ("none".equals(authType)) {
      return;
    }
    ActionDefinition.AuthConfig auth = request.getAuth();
    if (Objects.isNull(auth)) {
      throw invalid("请配置鉴权参数");
    }
    if ("bearer".equals(authType)) {
      requireSecretRef("Bearer Token", auth.getTokenRef(), envVarMap);
    } else if ("apikey".equals(authType)) {
      String apiKeyIn = isBlank(auth.getApiKeyIn()) ? "header"
          : auth.getApiKeyIn().trim().toLowerCase(Locale.ROOT);
      if (!ALLOWED_API_KEY_IN.contains(apiKeyIn)) {
        throw invalid("API Key 位置不合法：" + auth.getApiKeyIn());
      }
      if (isBlank(auth.getApiKeyName())) {
        throw invalid("API Key 参数名不能为空");
      }
      requireReferencesExist("API Key 参数名", auth.getApiKeyName(), envVarMap);
      requireSecretRef("API Key", auth.getApiKeyValue(), envVarMap);
    } else if ("basic".equals(authType)) {
      if (isBlank(auth.getUsername())) {
        throw invalid("Basic 用户名不能为空");
      }
      requireReferencesExist("Basic 用户名", auth.getUsername(), envVarMap);
      requireSecretRef("Basic 密码", auth.getPasswordRef(), envVarMap);
    } else if ("oauth2".equals(authType)) {
      if (isBlank(auth.getOauthTokenUrl())) {
        throw invalid("OAuth2 Token 地址不能为空");
      }
      requireReferencesExist("OAuth2 Token 地址", auth.getOauthTokenUrl(), envVarMap);
      if (isBlank(auth.getOauthClientId())) {
        throw invalid("OAuth2 ClientId 不能为空");
      }
      requireReferencesExist("OAuth2 ClientId", auth.getOauthClientId(), envVarMap);
      requireSecretRef("OAuth2 ClientSecret", auth.getOauthClientSecret(), envVarMap);
      if (!isBlank(auth.getOauthScope())) {
        requireReferencesExist("OAuth2 Scope", auth.getOauthScope(), envVarMap);
      }
    } else if ("aksk".equals(authType)) {
      if (isBlank(auth.getAkRef())) {
        throw invalid("AccessKey 不能为空");
      }
      requireReferencesExist("AccessKey", auth.getAkRef(), envVarMap);
      requireSecretRef("SecretKey", auth.getSkRef(), envVarMap);
      if (!isBlank(auth.getSignAlgorithm())) {
        String algorithm = auth.getSignAlgorithm().trim().toUpperCase(Locale.ROOT);
        if (!ALLOWED_SIGN_ALGORITHMS.contains(algorithm)) {
          throw invalid("不支持的签名算法：" + auth.getSignAlgorithm());
        }
      }
    }
  }

  private void validateKeyValues(String label, List<ActionDefinition.KeyValue> keyValues) {
    if (Objects.isNull(keyValues)) {
      return;
    }
    Set<String> names = new LinkedHashSet<>();
    for (ActionDefinition.KeyValue kv : keyValues) {
      if (Objects.isNull(kv)) {
        continue;
      }
      if (isBlank(kv.getName())) {
        if (isNotBlank(kv.getValue())) {
          throw invalid(label + "名称不能为空");
        }
        continue;
      }
      String name = kv.getName().trim();
      if (!names.add(name)) {
        throw invalid(label + "名称重复：" + name);
      }
    }
  }

  private void validateFormFields(List<ActionDefinition.FormField> formFields) {
    if (Objects.isNull(formFields)) {
      return;
    }
    Set<String> names = new LinkedHashSet<>();
    for (ActionDefinition.FormField field : formFields) {
      if (Objects.isNull(field)) {
        continue;
      }
      if (isBlank(field.getName())) {
        if (isNotBlank(field.getValue())) {
          throw invalid("表单字段名称不能为空");
        }
        continue;
      }
      String name = field.getName().trim();
      if (!names.add(name)) {
        throw invalid("表单字段名称重复：" + name);
      }
    }
  }

  private void validatePoll(ActionDefinition.PollConfig poll) {
    if (Objects.isNull(poll) || !Boolean.TRUE.equals(poll.getEnabled())) {
      return;
    }
    if (isBlank(poll.getUrl())) {
      throw invalid("状态查询地址不能为空");
    }
    if (isBlank(poll.getCompareKey())) {
      throw invalid("状态查询断言字段不能为空");
    }
    validateOperator("状态查询操作符", poll.getOperator());
    if (Boolean.TRUE.equals(poll.getAdvanced())) {
      if (Objects.nonNull(poll.getIntervalSec()) && poll.getIntervalSec() <= 0) {
        throw invalid("轮询间隔必须大于 0");
      }
      if (Objects.nonNull(poll.getTimeoutSec()) && poll.getTimeoutSec() <= 0) {
        throw invalid("轮询超时必须大于 0");
      }
      if (isNotBlank(poll.getBackoff())) {
        String backoff = poll.getBackoff().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_BACKOFF.contains(backoff)) {
          throw invalid("轮询退避策略不合法：" + poll.getBackoff());
        }
      }
    }
  }

  private Set<String> validateInputs(ActionDefinition definition,
      Map<String, ActionEnvVarBO> envVarMap) {
    Set<String> keys = new LinkedHashSet<>();
    if (Objects.isNull(definition.getInputs())) {
      return keys;
    }
    for (ActionDefinition.InputDef input : definition.getInputs()) {
      if (Objects.isNull(input)) {
        continue;
      }
      String key = trimToEmpty(input.getKey());
      if (key.isEmpty()) {
        throw invalid("编排参数名不能为空");
      }
      if (!KEY_PATTERN.matcher(key).matches()) {
        throw invalid("编排参数名不合法：" + key);
      }
      if (!keys.add(key)) {
        throw invalid("编排参数重名：" + key);
      }
      if (envVarMap.containsKey(key)) {
        throw invalid("编排参数与环境变量重名：" + key);
      }
    }
    return keys;
  }

  private void validateExtracts(ActionDefinition definition, Map<String, ActionEnvVarBO> envVarMap,
      Set<String> inputKeys) {
    if (Objects.isNull(definition.getExtracts())) {
      return;
    }
    Set<String> names = new LinkedHashSet<>();
    for (ActionDefinition.ExtractDef extract : definition.getExtracts()) {
      if (Objects.isNull(extract)) {
        continue;
      }
      String name = trimToEmpty(extract.getName());
      if (name.isEmpty()) {
        throw invalid("响应提取变量名不能为空");
      }
      if (!KEY_PATTERN.matcher(name).matches()) {
        throw invalid("响应提取变量名不合法：" + name);
      }
      if (!names.add(name)) {
        throw invalid("响应提取变量重名：" + name);
      }
      if (envVarMap.containsKey(name)) {
        throw invalid("响应提取变量与环境变量重名：" + name);
      }
      if (inputKeys.contains(name)) {
        throw invalid("响应提取变量与编排参数重名：" + name);
      }
      if (isBlank(extract.getPath())) {
        throw invalid("响应提取路径不能为空：" + name);
      }
      if (isNotBlank(extract.getSource())) {
        String source = extract.getSource().trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_EXTRACT_SOURCES.contains(source)) {
          throw invalid("响应提取来源不合法：" + extract.getSource());
        }
      }
    }
  }

  private void validateAssertions(ActionDefinition definition) {
    if (Objects.isNull(definition.getAssertions())) {
      return;
    }
    for (ActionDefinition.AssertionDef assertion : definition.getAssertions()) {
      if (Objects.isNull(assertion)) {
        continue;
      }
      if (isBlank(assertion.getCompareKey())) {
        throw invalid("断言字段不能为空");
      }
      validateOperator("断言操作符", assertion.getOperator());
    }
  }

  private void validateOperator(String label, String operator) {
    if (isBlank(operator)) {
      throw invalid(label + "不能为空");
    }
    if (!ALLOWED_OPERATORS.contains(operator.trim())) {
      throw invalid(label + "不合法：" + operator);
    }
  }

  /**
   * 敏感引用必须整体是 ${KEY}，且 KEY 必须是当前环境已登记的敏感变量
   */
  private void requireSecretRef(String label, String value, Map<String, ActionEnvVarBO> envVarMap) {
    if (isBlank(value)) {
      throw invalid(label + "不能为空");
    }
    Matcher matcher = PLACEHOLDER_FULL.matcher(value.trim());
    if (!matcher.matches()) {
      throw invalid(label + "必须使用 ${变量名} 引用调用环境中的敏感变量");
    }
    String key = matcher.group(1);
    ActionEnvVarBO variable = envVarMap.get(key);
    if (Objects.isNull(variable)) {
      throw invalid(label + "引用的环境变量不存在：" + key);
    }
    if (!Objects.equals(variable.getIsSecret(), 1)) {
      throw invalid(label + "必须引用敏感变量：" + key);
    }
  }

  /**
   * 普通字段允许字面量或 ${KEY} 引用，出现占位符时要求变量已在当前环境中登记
   */
  private void requireReferencesExist(String label, String text,
      Map<String, ActionEnvVarBO> envVarMap) {
    if (isBlank(text)) {
      return;
    }
    Matcher matcher = PLACEHOLDER.matcher(text);
    while (matcher.find()) {
      String key = matcher.group(1);
      if (!envVarMap.containsKey(key)) {
        throw invalid(label + "引用的环境变量不存在：" + key);
      }
    }
  }

  private static ApiException invalid(String message) {
    return new ApiException(ErrorCode.ACTION_DEFINITION_INVALID, message);
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }

  private static boolean isNotBlank(String value) {
    return !isBlank(value);
  }

  private static String trimToEmpty(String value) {
    return Objects.isNull(value) ? "" : value.trim();
  }
}
