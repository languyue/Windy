package com.zj.pipeline.service;

import com.zj.common.utils.OAuth2TokenFetcher;
import com.zj.common.utils.SecretCipher;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.node.HttpContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.support.ActionRequestAssembler;
import com.zj.contract.support.PlaceholderResolver;
import com.zj.contract.support.ResponseValueExtractor;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.pipeline.entity.dto.ActionTestRequest;
import com.zj.pipeline.entity.dto.ActionTestResult;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Action 连接测试：加载并解密调用环境变量，组装请求后由服务端真实发起一次调用。
 *
 * @author guyuelan
 */
@Service
public class ActionTestService {

  private static final int MAX_RESPONSE_LENGTH = 20000;

  private static final int MAX_BACKOFF_EXPONENT = 5;

  private static final long MAX_BACKOFF_SECONDS = 300;

  private static final String MASK = "******";

  private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern(
      "yyyy-MM-dd HH:mm:ss");

  private static final MediaType JSON_MEDIA_TYPE = MediaType.parse(
      "application/json; charset=utf-8");

  private static final MediaType TEXT_MEDIA_TYPE = MediaType.parse("text/plain; charset=utf-8");

  private static final List<String> SENSITIVE_HEADER_NAMES = Arrays.asList(
      "authorization", "proxy-authorization", "cookie", "set-cookie", "x-api-key", "api-key",
      "apikey");

  private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(
      "\\$\\{([A-Za-z_][A-Za-z0-9_.]*)}");

  /**
   * 疑似漏写 $ 的单花括号占位符（如 {recordId}），变量引用应为 ${recordId}
   */
  private static final Pattern SINGLE_BRACE_PATTERN = Pattern.compile(
      "(?<!\\$)\\{([A-Za-z_][A-Za-z0-9_.]*)\\}");

  private final ActionDefinitionValidator definitionValidator;

  private final ActionEnvService actionEnvService;

  private final OkHttpClient httpClient = new OkHttpClient.Builder()
      .connectTimeout(10, TimeUnit.SECONDS)
      .readTimeout(30, TimeUnit.SECONDS)
      .writeTimeout(30, TimeUnit.SECONDS)
      .build();

  public ActionTestService(ActionDefinitionValidator definitionValidator,
      ActionEnvService actionEnvService) {
    this.definitionValidator = definitionValidator;
    this.actionEnvService = actionEnvService;
  }

  public ActionTestResult testAction(ActionTestRequest request) {
    if (Objects.isNull(request) || Objects.isNull(request.getDefinition())) {
      throw new ApiException(ErrorCode.ACTION_DEFINITION_INVALID, "定义不能为空");
    }
    ActionDefinition definition = request.getDefinition();
    if (isNotBlank(request.getEnvId())) {
      definition.setEnvId(request.getEnvId().trim());
    }

    ActionTestResult result = new ActionTestResult();
    List<ActionTestResult.TestStep> steps = new ArrayList<>();
    result.setSteps(steps);
    long started = System.currentTimeMillis();
    long stepStarted = started;
    String currentPhase = "加载调用环境变量";
    try {
      List<ActionEnvVarBO> envVars = definitionValidator.validate(definition);
      Map<String, String> envValues = decryptVariables(envVars);
      List<String> secretValues = collectSecretValues(envVars, envValues);
      String envId = definition.getEnvId().trim();
      int secretCount = 0;
      if (Objects.nonNull(envVars)) {
        for (ActionEnvVarBO variable : envVars) {
          if (Objects.nonNull(variable) && Objects.equals(variable.getIsSecret(), 1)) {
            secretCount++;
          }
        }
      }
      addStep(steps, currentPhase, true,
          "环境 " + envId + " 共 " + envValues.size() + " 个变量，敏感凭据 " + secretCount
              + " 个（服务端解密，结果中已脱敏）", stepStarted);

      currentPhase = "组装 HTTP 请求";
      stepStarted = System.currentTimeMillis();
      String oauthToken = fetchOauthToken(definition, envValues);
      ActionRequestAssembler.Assembled assembled = ActionRequestAssembler.assemble(definition,
          Collections.emptyMap(), envValues, oauthToken);
      HttpContext context = assembled.getRequest();
      ActionTestResult.RequestInfo requestInfo = buildRequestInfo(context, secretValues);
      result.setRequest(requestInfo);
      String suspiciousRequestPlaceholders = findSingleBracePlaceholders(context.getUrl());
      if (isNotBlank(suspiciousRequestPlaceholders)) {
        String error = "请求地址存在疑似变量占位符：" + suspiciousRequestPlaceholders
            + "，变量引用请使用 ${变量名} 语法";
        result.setSuccess(false);
        result.setError(error);
        addStep(steps, currentPhase, false, error, stepStarted);
        return result;
      }
      addStep(steps, currentPhase, true,
          requestInfo.getMethod() + " " + requestInfo.getUrl(), stepStarted);

      currentPhase = "发送 HTTP 请求并接收响应";
      stepStarted = System.currentTimeMillis();
      HttpResult httpResult = execute(context);
      ActionTestResult.ResponseInfo responseInfo = buildResponseInfo(httpResult, secretValues);
      result.setResponseDetail(responseInfo);
      result.setStatus(httpResult.status);
      result.setResponse(responseInfo.getBody());
      addStep(steps, currentPhase, true,
          "HTTP " + httpResult.status
              + (isBlank(httpResult.statusText) ? "" : " " + httpResult.statusText),
          stepStarted);

      boolean mainSuccess = is2xx(httpResult.status);
      currentPhase = "校验响应状态";
      stepStarted = System.currentTimeMillis();
      boolean pollEnabled = hasEnabledPoll(definition);
      if (!mainSuccess) {
        result.setSuccess(false);
        result.setError("接口返回非 2xx 状态码：" + httpResult.status);
        addStep(steps, currentPhase, false, result.getError(), stepStarted);
      } else if (!pollEnabled) {
        result.setSuccess(true);
        actionEnvService.markAvailable(envId);
        addStep(steps, currentPhase, true,
            "HTTP " + httpResult.status + " 属于 2xx，连接测试通过", stepStarted);
      } else {
        addStep(steps, currentPhase, true,
            "HTTP " + httpResult.status + " 属于 2xx，继续校验状态查询（轮询）", stepStarted);
        boolean pollSuccess = testPoll(definition, assembled, parseResponseMap(httpResult.body),
            secretValues, result, steps);
        result.setSuccess(pollSuccess);
        if (pollSuccess) {
          actionEnvService.markAvailable(envId);
        }
      }
    } catch (Exception e) {
      result.setSuccess(false);
      result.setError(describeError(e));
      addStep(steps, currentPhase, false, result.getError(), stepStarted);
    } finally {
      result.setDurationMs(System.currentTimeMillis() - started);
      result.setAt(LocalDateTime.now().format(TIME_FORMATTER));
    }
    return result;
  }

  private boolean hasEnabledPoll(ActionDefinition definition) {
    ActionDefinition.RequestConfig request = definition.getRequest();
    ActionDefinition.PollConfig poll = Objects.isNull(request) ? null : request.getPoll();
    return Objects.nonNull(poll) && Boolean.TRUE.equals(poll.getEnabled());
  }

  /**
   * 状态查询（轮询）测试：与运行期一致判断是否继续轮询。
   * 持续轮询条件成立 -> 等待后继续查询；不成立 -> 结束轮询；超过超时时间 -> TIMEOUT。
   */
  private boolean testPoll(ActionDefinition definition, ActionRequestAssembler.Assembled assembled,
      Map<String, Object> mainResponse, List<String> secretValues, ActionTestResult result,
      List<ActionTestResult.TestStep> steps) {
    ActionDefinition.RequestConfig request = definition.getRequest();
    ActionDefinition.PollConfig poll = Objects.isNull(request) ? null : request.getPoll();
    if (Objects.isNull(poll) || !Boolean.TRUE.equals(poll.getEnabled())) {
      return true;
    }
    RefreshContext refresh = assembled.getRefresh();
    ActionTestResult.PollInfo pollInfo = new ActionTestResult.PollInfo();
    pollInfo.setExecuted(false);
    pollInfo.setSuccess(false);
    pollInfo.setAttempts(0);
    pollInfo.setTimedOut(false);
    String pollMethod = isBlank(refresh.getMethod()) ? "GET"
        : refresh.getMethod().trim().toUpperCase(Locale.ROOT);
    boolean advanced = Boolean.TRUE.equals(poll.getAdvanced());
    int intervalSec = advanced && Objects.nonNull(poll.getIntervalSec()) && poll.getIntervalSec() > 0
        ? poll.getIntervalSec() : 5;
    int timeoutSec = advanced && Objects.nonNull(poll.getTimeoutSec()) && poll.getTimeoutSec() > 0
        ? poll.getTimeoutSec() : 3600;
    String backoff = "exponential".equalsIgnoreCase(
        isBlank(poll.getBackoff()) ? "fixed" : poll.getBackoff().trim())
        ? "exponential" : "fixed";
    Object expected = Objects.nonNull(refresh.getLoopExpression())
        ? refresh.getLoopExpression().getValue() : poll.getValue();
    String expectedText = expected == null ? null : String.valueOf(expected);
    pollInfo.setMethod(pollMethod);
    pollInfo.setReuseAuth(!Boolean.FALSE.equals(poll.getReuseAuth()));
    pollInfo.setCompareKey(poll.getCompareKey());
    pollInfo.setValueType(poll.getValueType());
    pollInfo.setOperator(poll.getOperator());
    pollInfo.setExpectedValue(
        expected == null ? "" : maskSecrets(expectedText, secretValues));
    pollInfo.setAdvanced(advanced);
    pollInfo.setIntervalSec(intervalSec);
    pollInfo.setTimeoutSec(timeoutSec);
    pollInfo.setBackoff(backoff);
    pollInfo.setWaitForReady(Boolean.TRUE.equals(poll.getWaitForReady()));
    result.setPoll(pollInfo);

    long stepStarted = System.currentTimeMillis();
    String currentPhase = "解析触发响应提取变量";
    Map<String, Object> triggerContext;
    try {
      triggerContext = ResponseValueExtractor.extractAll(mainResponse, definition.getExtracts(),
          ActionRequestAssembler.SOURCE_TRIGGER);
      String detail = triggerContext.isEmpty() ? "未配置或未提取到触发响应变量"
          : "提取到变量：" + String.join("、", triggerContext.keySet());
      addStep(steps, currentPhase, true, detail, stepStarted);
    } catch (Exception e) {
      String error = describeError(e);
      pollInfo.setError(error);
      result.setError("状态查询测试失败：" + error);
      addStep(steps, currentPhase, false, error, stepStarted);
      return false;
    }

    currentPhase = "组装状态查询请求（轮询）";
    stepStarted = System.currentTimeMillis();
    HttpContext pollContext;
    try {
      String url = PlaceholderResolver.resolve(refresh.getUrl(), triggerContext);
      pollInfo.setUrl(maskSecrets(url, secretValues));
      Map<String, String> headers = new LinkedHashMap<>();
      if (Objects.nonNull(refresh.getHeaders())) {
        refresh.getHeaders().forEach((name, value) -> {
          if (isNotBlank(name)) {
            headers.put(name.trim(), PlaceholderResolver.resolve(value, triggerContext));
          }
        });
      }
      pollContext = HttpContext.builder()
          .url(url)
          .method(pollMethod)
          .headers(headers)
          .bodyType(isBlank(refresh.getBodyType()) ? "json" : refresh.getBodyType())
          .body(new LinkedHashMap<>())
          .build();
      ActionTestResult.RequestInfo pollRequest = buildRequestInfo(pollContext, secretValues);
      pollInfo.setRequest(pollRequest);
      String unresolved = findUnresolvedPlaceholders(url);
      if (isNotBlank(unresolved)) {
        String error = "状态查询地址存在未替换的变量占位符：" + unresolved;
        pollInfo.setError(error);
        result.setError("状态查询测试失败：" + error);
        addStep(steps, currentPhase, false, error, stepStarted);
        return false;
      }
      String suspiciousPollPlaceholders = findSingleBracePlaceholders(url);
      if (isNotBlank(suspiciousPollPlaceholders)) {
        String error = "状态查询地址存在疑似变量占位符：" + suspiciousPollPlaceholders
            + "，变量引用请使用 ${变量名} 语法";
        pollInfo.setError(error);
        result.setError("状态查询测试失败：" + error);
        addStep(steps, currentPhase, false, error, stepStarted);
        return false;
      }
      addStep(steps, currentPhase, true,
          pollRequest.getMethod() + " " + pollRequest.getUrl(), stepStarted);
    } catch (Exception e) {
      String error = describeError(e);
      pollInfo.setError(error);
      result.setError("状态查询测试失败：" + error);
      addStep(steps, currentPhase, false, error, stepStarted);
      return false;
    }

    long pollStartedAt = System.currentTimeMillis();
    long timeoutMs = TimeUnit.SECONDS.toMillis(timeoutSec);
    int attempt = 0;
    while (true) {
      attempt++;
      pollInfo.setAttempts(attempt);
      pollInfo.setExecuted(true);
      String requestPhase = "发送状态查询请求（第 " + attempt + " 次）";
      long queryStarted = System.currentTimeMillis();
      HttpResult pollHttpResult;
      try {
        pollHttpResult = execute(pollContext);
      } catch (Exception e) {
        String error = describeError(e);
        pollInfo.setError(error);
        result.setError("状态查询测试失败：" + error);
        addStep(steps, requestPhase, false, error, queryStarted);
        return false;
      }
      ActionTestResult.ResponseInfo pollResponse = buildResponseInfo(pollHttpResult, secretValues);
      pollInfo.setResponseDetail(pollResponse);
      addStep(steps, requestPhase, true,
          "HTTP " + pollHttpResult.status
              + (isBlank(pollHttpResult.statusText) ? "" : " " + pollHttpResult.statusText),
          queryStarted);

      String judgePhase = "判断是否继续轮询（第 " + attempt + " 次）";
      long judgeStarted = System.currentTimeMillis();
      Map<String, Object> pollResponseMap = parseResponseMap(pollHttpResult.body);
      Object rawActual = ResponseValueExtractor.extract(pollResponseMap, poll.getCompareKey());
      if (Objects.isNull(rawActual) && pollResponseMap.containsKey(poll.getCompareKey())) {
        rawActual = pollResponseMap.get(poll.getCompareKey());
      }
      pollInfo.setActualValue(maskJsonValue(rawActual, secretValues));
      if (!is2xx(pollHttpResult.status)) {
        String error = "状态查询接口返回非 2xx 状态码：" + pollHttpResult.status;
        pollInfo.setError(error);
        result.setError("状态查询测试失败：" + error);
        addStep(steps, judgePhase, false, error, judgeStarted);
        return false;
      }
      String conditionText = formatCondition(pollInfo);
      boolean waitForReady = Boolean.TRUE.equals(poll.getWaitForReady());
      boolean dataNotReady = waitForReady && Objects.isNull(rawActual);
      boolean matched = false;
      if (!dataNotReady) {
        try {
          matched = matchesContinueCondition(rawActual, poll.getOperator(), poll.getValueType(),
              expectedText);
        } catch (Exception e) {
          String error = "轮询条件判断失败：" + describeError(e);
          pollInfo.setError(error);
          result.setError("状态查询测试失败：" + error);
          addStep(steps, judgePhase, false, error, judgeStarted);
          return false;
        }
        pollInfo.setConditionMatched(matched);
        if (!matched) {
          pollInfo.setDecision("STOP");
          pollInfo.setSuccess(true);
          addStep(steps, judgePhase, true,
              "HTTP " + pollHttpResult.status + " 属于 2xx；持续轮询条件 " + conditionText
                  + " 不成立，结束轮询，连接测试通过", judgeStarted);
          return true;
        }
      } else {
        pollInfo.setConditionMatched(false);
      }

      String continueReason = dataNotReady
          ? "未获取到判定字段 " + poll.getCompareKey() + "，按「等待数据就绪」继续轮询"
          : "持续轮询条件 " + conditionText + " 成立，保持 RUNNING，应继续轮询";
      long elapsed = System.currentTimeMillis() - pollStartedAt;
      if (elapsed >= timeoutMs) {
        return failPollTimeout(pollInfo, result, steps, continueReason, timeoutSec);
      }
      long delaySec = nextPollDelaySeconds(intervalSec, backoff, attempt - 1);
      long delayMs = TimeUnit.SECONDS.toMillis(delaySec);
      long remainingMs = timeoutMs - elapsed;
      long waitMs = Math.min(delayMs, remainingMs);
      pollInfo.setDecision("CONTINUE");
      addStep(steps, judgePhase, true,
          "HTTP " + pollHttpResult.status + " 属于 2xx；" + continueReason + "；等待 "
              + formatWait(waitMs)
              + (waitMs < delayMs ? " 后达到轮询超时" : " 后发起第 " + (attempt + 1) + " 次查询"),
          judgeStarted);
      try {
        Thread.sleep(waitMs);
      } catch (InterruptedException e) {
        Thread.currentThread().interrupt();
        String error = "轮询等待被中断";
        pollInfo.setError(error);
        result.setError("状态查询测试失败：" + error);
        addStep(steps, "等待下次轮询", false, error, System.currentTimeMillis());
        return false;
      }
      if (System.currentTimeMillis() - pollStartedAt >= timeoutMs) {
        return failPollTimeout(pollInfo, result, steps, continueReason, timeoutSec);
      }
    }
  }

  private boolean failPollTimeout(ActionTestResult.PollInfo pollInfo, ActionTestResult result,
      List<ActionTestResult.TestStep> steps, String continueReason, int timeoutSec) {
    long started = System.currentTimeMillis();
    pollInfo.setDecision("TIMEOUT");
    pollInfo.setTimedOut(true);
    String error = "轮询超时（超时配置 " + timeoutSec + "s），" + continueReason;
    pollInfo.setError(error);
    result.setError("状态查询测试失败：" + error);
    addStep(steps, "状态查询轮询超时", false, error, started);
    return false;
  }

  private static long nextPollDelaySeconds(int intervalSec, String backoff,
      int completedAttempts) {
    int base = intervalSec > 0 ? intervalSec : 5;
    if (!"exponential".equalsIgnoreCase(backoff)) {
      return base;
    }
    int exponent = Math.min(Math.max(completedAttempts, 0), MAX_BACKOFF_EXPONENT);
    return Math.min(base * (1L << exponent), MAX_BACKOFF_SECONDS);
  }

  private static String formatWait(long waitMs) {
    if (waitMs >= 1000 && waitMs % 1000 == 0) {
      return (waitMs / 1000) + "s";
    }
    return Math.max(1L, waitMs) + "ms";
  }

  /**
   * 与运行期 HttpTrigger.queryStatus 的 loopExpression 判定保持一致：
   * 返回 true 表示条件成立，应继续保持 RUNNING 并继续轮询。
   */
  private static boolean matchesContinueCondition(Object actual, String operator, String valueType,
      String expected) {
    String op = normalizePollOperator(operator, valueType);
    switch (op) {
      case "equal":
        return Objects.equals(String.valueOf(actual), expected);
      case "not_equal":
        return !Objects.equals(String.valueOf(actual), expected);
      case "not_null":
        return Objects.nonNull(actual) && isNotBlank(String.valueOf(actual));
      case "enum_match":
        return isNotBlank(expected) && Arrays.asList(expected.split(","))
            .contains(String.valueOf(actual));
      case "=": {
        Double actualNumber = parseNumber(actual);
        Double expectedNumber = parseNumber(expected);
        return Objects.nonNull(actualNumber) && Objects.nonNull(expectedNumber)
            && Double.compare(actualNumber, expectedNumber) == 0;
      }
      case ">":
      case ">=":
      case "<":
      case "<=": {
        Double actualNumber = parseNumber(actual);
        Double expectedNumber = parseNumber(expected);
        if (Objects.isNull(actualNumber) || Objects.isNull(expectedNumber)) {
          return false;
        }
        int compared = Double.compare(actualNumber, expectedNumber);
        if (">".equals(op)) {
          return compared > 0;
        }
        if (">=".equals(op)) {
          return compared >= 0;
        }
        if ("<".equals(op)) {
          return compared < 0;
        }
        return compared <= 0;
      }
      case "json_equal":
      case "json_list_equal": {
        Object expectedObject = parseJsonValue(expected);
        Object actualObject = actual instanceof String ? parseJsonValue((String) actual) : actual;
        return Objects.nonNull(expectedObject) && Objects.nonNull(actualObject)
            && jsonContains(expectedObject, actualObject);
      }
      default:
        throw new IllegalArgumentException("不支持的轮询操作符：" + operator);
    }
  }

  private static String normalizePollOperator(String operator, String valueType) {
    String op = isBlank(operator) ? "" : operator.trim().toLowerCase(Locale.ROOT);
    switch (op) {
      case "eq":
      case "==":
        return isNumericType(valueType) ? "=" : "equal";
      case "ne":
      case "!=":
      case "<>":
        return "not_equal";
      case "gt":
        return ">";
      case "gte":
        return ">=";
      case "lt":
        return "<";
      case "lte":
        return "<=";
      default:
        return op;
    }
  }

  private static boolean isNumericType(String valueType) {
    String type = isBlank(valueType) ? "" : valueType.trim().toLowerCase(Locale.ROOT);
    return "integer".equals(type) || "int".equals(type) || "long".equals(type)
        || "number".equals(type) || "float".equals(type) || "double".equals(type);
  }

  private static Double parseNumber(Object value) {
    if (Objects.isNull(value)) {
      return null;
    }
    String text = String.valueOf(value).trim();
    if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
      return null;
    }
    try {
      return Double.parseDouble(text);
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static Object parseJsonValue(String text) {
    if (isBlank(text)) {
      return null;
    }
    try {
      return ContractJson.read(text, Object.class);
    } catch (RuntimeException e) {
      return null;
    }
  }

  @SuppressWarnings("unchecked")
  private static boolean jsonContains(Object expected, Object actual) {
    if (expected instanceof Map) {
      if (!(actual instanceof Map)) {
        return false;
      }
      Map<Object, Object> expectMap = (Map<Object, Object>) expected;
      Map<Object, Object> actualMap = (Map<Object, Object>) actual;
      for (Map.Entry<Object, Object> entry : expectMap.entrySet()) {
        if (!actualMap.containsKey(entry.getKey())
            || !jsonContains(entry.getValue(), actualMap.get(entry.getKey()))) {
          return false;
        }
      }
      return true;
    }
    if (expected instanceof List) {
      if (!(actual instanceof List)) {
        return false;
      }
      List<Object> expectList = (List<Object>) expected;
      List<Object> actualList = (List<Object>) actual;
      if (expectList.size() > actualList.size()) {
        return false;
      }
      for (int i = 0; i < expectList.size(); i++) {
        if (!jsonContains(expectList.get(i), actualList.get(i))) {
          return false;
        }
      }
      return true;
    }
    if (Objects.isNull(expected) || Objects.isNull(actual)) {
      return Objects.equals(expected, actual);
    }
    return Objects.equals(String.valueOf(expected), String.valueOf(actual));
  }

  private Map<String, String> decryptVariables(List<ActionEnvVarBO> envVars) {
    Map<String, String> envValues = new LinkedHashMap<>();
    if (Objects.isNull(envVars)) {
      return envValues;
    }
    for (ActionEnvVarBO variable : envVars) {
      if (Objects.isNull(variable) || isBlank(variable.getVarKey())) {
        continue;
      }
      String value = Objects.equals(variable.getIsSecret(), 1)
          ? SecretCipher.decrypt(variable.getVarValue()) : variable.getVarValue();
      envValues.put(variable.getVarKey().trim(), value == null ? "" : value);
    }
    return envValues;
  }

  private List<String> collectSecretValues(List<ActionEnvVarBO> envVars,
      Map<String, String> envValues) {
    List<String> secretValues = new ArrayList<>();
    if (Objects.isNull(envVars)) {
      return secretValues;
    }
    for (ActionEnvVarBO variable : envVars) {
      if (Objects.isNull(variable) || !Objects.equals(variable.getIsSecret(), 1)
          || isBlank(variable.getVarKey())) {
        continue;
      }
      String value = envValues.get(variable.getVarKey().trim());
      if (isNotBlank(value) && !secretValues.contains(value)) {
        secretValues.add(value);
      }
    }
    secretValues.sort((left, right) -> Integer.compare(right.length(), left.length()));
    return secretValues;
  }

  private ActionTestResult.RequestInfo buildRequestInfo(HttpContext context,
      List<String> secretValues) {
    ActionTestResult.RequestInfo info = new ActionTestResult.RequestInfo();
    String method = isBlank(context.getMethod()) ? "POST"
        : context.getMethod().trim().toUpperCase(Locale.ROOT);
    String bodyType = isBlank(context.getBodyType()) ? "json"
        : context.getBodyType().trim().toLowerCase(Locale.ROOT);
    info.setMethod(method);
    info.setUrl(maskSecrets(context.getUrl(), secretValues));
    info.setBodyType(bodyType);

    Map<String, String> headers = new LinkedHashMap<>();
    if (Objects.nonNull(context.getHeaders())) {
      context.getHeaders().forEach((name, value) -> {
        if (isBlank(name) || isSnapshotSkippedHeader(name)) {
          return;
        }
        headers.put(name.trim(), value == null ? "" : value);
      });
    }

    boolean hasBody = !("GET".equals(method) || "HEAD".equals(method) || "none".equals(bodyType));
    if (!hasBody) {
      removeHeader(headers, "Content-Type");
      info.setHeaders(maskHeaders(headers, secretValues));
      return info;
    }

    String configuredContentType = getHeader(headers, "Content-Type");
    if ("raw".equals(bodyType)) {
      String raw = context.getRawBody();
      if (Objects.isNull(raw) && Objects.nonNull(context.getBody())) {
        raw = ContractJson.write(context.getBody());
      }
      info.setRawBody(maskSecrets(raw == null ? "" : raw, secretValues));
      removeHeader(headers, "Content-Type");
      putHeader(headers, "Content-Type", isNotBlank(configuredContentType)
          ? configuredContentType : defaultContentType(bodyType));
    } else {
      info.setBody(maskJsonValue(context.getBody(), secretValues));
      removeHeader(headers, "Content-Type");
      putHeader(headers, "Content-Type", defaultContentType(bodyType));
    }
    info.setHeaders(maskHeaders(headers, secretValues));
    return info;
  }

  private static String defaultContentType(String bodyType) {
    if ("form-data".equals(bodyType)) {
      return "multipart/form-data";
    }
    if ("x-www-form-urlencoded".equals(bodyType)) {
      return "application/x-www-form-urlencoded";
    }
    if ("raw".equals(bodyType)) {
      return "text/plain; charset=utf-8";
    }
    return "application/json; charset=utf-8";
  }

  private static String getHeader(Map<String, String> headers, String targetName) {
    for (Map.Entry<String, String> entry : headers.entrySet()) {
      if (targetName.equalsIgnoreCase(entry.getKey())) {
        return entry.getValue();
      }
    }
    return null;
  }

  private static void removeHeader(Map<String, String> headers, String targetName) {
    headers.entrySet().removeIf(entry -> targetName.equalsIgnoreCase(entry.getKey()));
  }

  private static void putHeader(Map<String, String> headers, String name, String value) {
    headers.put(name, value == null ? "" : value);
  }

  private Map<String, String> maskHeaders(Map<String, String> headers,
      List<String> secretValues) {
    Map<String, String> masked = new LinkedHashMap<>();
    if (Objects.isNull(headers)) {
      return masked;
    }
    headers.forEach((name, value) -> {
      if (isBlank(name)) {
        return;
      }
      String key = name.trim();
      if (SENSITIVE_HEADER_NAMES.contains(key.toLowerCase(Locale.ROOT))) {
        masked.put(key, MASK);
      } else {
        masked.put(key, maskSecrets(value == null ? "" : value, secretValues));
      }
    });
    return masked;
  }

  private static Object maskJsonValue(Object value, List<String> secretValues) {
    if (value instanceof String) {
      return maskSecrets((String) value, secretValues);
    }
    if (value instanceof Map) {
      Map<String, Object> maskedMap = new LinkedHashMap<>();
      ((Map<?, ?>) value).forEach((key, item) -> maskedMap.put(
          key == null ? "" : String.valueOf(key), maskJsonValue(item, secretValues)));
      return maskedMap;
    }
    if (value instanceof List) {
      List<Object> maskedList = new ArrayList<>();
      for (Object item : (List<?>) value) {
        maskedList.add(maskJsonValue(item, secretValues));
      }
      return maskedList;
    }
    return value;
  }

  private static String maskSecrets(String text, List<String> secretValues) {
    if (Objects.isNull(text) || text.isEmpty() || Objects.isNull(secretValues)
        || secretValues.isEmpty()) {
      return text;
    }
    String masked = text;
    for (String secret : secretValues) {
      if (isNotBlank(secret)) {
        masked = masked.replace(secret, MASK);
      }
    }
    return masked;
  }

  private static void addStep(List<ActionTestResult.TestStep> steps, String name, boolean success,
      String detail, long startedAt) {
    ActionTestResult.TestStep step = new ActionTestResult.TestStep();
    step.setName(name);
    step.setSuccess(success);
    step.setDetail(detail);
    step.setDurationMs(Math.max(0L, System.currentTimeMillis() - startedAt));
    steps.add(step);
  }

  private ActionTestResult.ResponseInfo buildResponseInfo(HttpResult httpResult,
      List<String> secretValues) {
    ActionTestResult.ResponseInfo responseInfo = new ActionTestResult.ResponseInfo();
    responseInfo.setStatus(httpResult.status);
    responseInfo.setStatusText(httpResult.statusText);
    responseInfo.setHeaders(maskHeaders(httpResult.headers, secretValues));
    responseInfo.setBody(maskSecrets(truncate(httpResult.body), secretValues));
    return responseInfo;
  }

  private static Map<String, Object> parseResponseMap(String body) {
    if (isBlank(body)) {
      return new LinkedHashMap<>();
    }
    try {
      Map<String, Object> result = ContractJson.readMap(body);
      return Objects.isNull(result) ? new LinkedHashMap<>() : result;
    } catch (RuntimeException e) {
      Map<String, Object> raw = new LinkedHashMap<>();
      raw.put("raw", body);
      return raw;
    }
  }

  private static String findUnresolvedPlaceholders(String text) {
    if (isBlank(text)) {
      return "";
    }
    Matcher matcher = PLACEHOLDER_PATTERN.matcher(text);
    List<String> placeholders = new ArrayList<>();
    while (matcher.find()) {
      if (!placeholders.contains(matcher.group())) {
        placeholders.add(matcher.group());
      }
    }
    return String.join(", ", placeholders);
  }

  static String findSingleBracePlaceholders(String text) {
    if (isBlank(text)) {
      return "";
    }
    Matcher matcher = SINGLE_BRACE_PATTERN.matcher(text);
    List<String> placeholders = new ArrayList<>();
    while (matcher.find()) {
      String placeholder = matcher.group();
      if (!placeholders.contains(placeholder)) {
        placeholders.add(placeholder);
      }
    }
    return String.join(", ", placeholders);
  }

  private static String formatCondition(ActionTestResult.PollInfo pollInfo) {
    String key = isBlank(pollInfo.getCompareKey()) ? "—" : pollInfo.getCompareKey();
    String operator = isBlank(pollInfo.getOperator()) ? "—" : pollInfo.getOperator();
    String expected = pollInfo.getExpectedValue() == null ? "—" : pollInfo.getExpectedValue();
    return key + " " + operator + " " + expected + "（当前值："
        + displayValue(pollInfo.getActualValue()) + "）";
  }

  private static String displayValue(Object value) {
    if (Objects.isNull(value)) {
      return "null";
    }
    if (value instanceof Map || value instanceof List) {
      try {
        return ContractJson.write(value);
      } catch (RuntimeException e) {
        return String.valueOf(value);
      }
    }
    return String.valueOf(value);
  }

  private static boolean is2xx(int status) {
    return status >= 200 && status < 300;
  }

  private String fetchOauthToken(ActionDefinition definition, Map<String, String> envValues) {
    ActionDefinition.RequestConfig request = definition.getRequest();
    if (Objects.isNull(request)) {
      return null;
    }
    String authType = isBlank(request.getAuthType()) ? "none"
        : request.getAuthType().trim().toLowerCase(Locale.ROOT);
    if (!"oauth2".equals(authType) || Objects.isNull(request.getAuth())) {
      return null;
    }
    ActionDefinition.AuthConfig auth = request.getAuth();
    Map<String, Object> variables = ActionRequestAssembler.resolveVariables(definition,
        Collections.emptyMap(), envValues);
    String tokenUrl = PlaceholderResolver.resolve(auth.getOauthTokenUrl(), variables);
    String clientId = PlaceholderResolver.resolve(auth.getOauthClientId(), variables);
    String clientSecret = PlaceholderResolver.resolve(auth.getOauthClientSecret(), variables);
    String scope = PlaceholderResolver.resolve(auth.getOauthScope(), variables);
    return OAuth2TokenFetcher.fetchToken(tokenUrl, clientId, clientSecret, scope);
  }

  private HttpResult execute(HttpContext context) throws IOException {
    String method = isBlank(context.getMethod()) ? "POST"
        : context.getMethod().trim().toUpperCase(Locale.ROOT);
    String bodyType = isBlank(context.getBodyType()) ? "json"
        : context.getBodyType().trim().toLowerCase(Locale.ROOT);
    RequestBody requestBody = buildRequestBody(context, method, bodyType);
    HttpUrl url = HttpUrl.parse(context.getUrl());
    if (Objects.isNull(url)) {
      throw new IllegalArgumentException("请求地址不合法：" + context.getUrl());
    }
    Request.Builder builder = new Request.Builder().url(url).method(method, requestBody);
    Map<String, String> headers = context.getHeaders();
    if (Objects.nonNull(headers)) {
      headers.forEach((name, value) -> {
        if (isBlank(name) || isSkippedHeader(name)) {
          return;
        }
        builder.header(name.trim(), value == null ? "" : value);
      });
    }
    try (Response response = httpClient.newCall(builder.build()).execute()) {
      HttpResult result = new HttpResult();
      result.status = response.code();
      result.statusText = response.message();
      Map<String, String> responseHeaders = new LinkedHashMap<>();
      for (String name : response.headers().names()) {
        responseHeaders.put(name, String.join(", ", response.headers(name)));
      }
      result.headers = responseHeaders;
      result.body = Objects.isNull(response.body()) ? "" : response.body().string();
      return result;
    }
  }

  private RequestBody buildRequestBody(HttpContext context, String method, String bodyType) {
    if ("GET".equals(method) || "HEAD".equals(method) || "none".equals(bodyType)) {
      return null;
    }
    if ("raw".equals(bodyType)) {
      String raw = context.getRawBody();
      if (Objects.isNull(raw) && Objects.nonNull(context.getBody())) {
        raw = ContractJson.write(context.getBody());
      }
      return RequestBody.create(resolveMediaType(context, TEXT_MEDIA_TYPE), raw == null ? "" : raw);
    }
    if ("form-data".equals(bodyType)) {
      MultipartBody.Builder builder = new MultipartBody.Builder().setType(MultipartBody.FORM);
      if (Objects.nonNull(context.getBody())) {
        context.getBody().forEach((key, value) -> builder.addFormDataPart(key,
            value == null ? "" : String.valueOf(value)));
      }
      return builder.build();
    }
    if ("x-www-form-urlencoded".equals(bodyType)) {
      FormBody.Builder builder = new FormBody.Builder();
      if (Objects.nonNull(context.getBody())) {
        context.getBody().forEach((key, value) -> builder.add(key,
            value == null ? "" : String.valueOf(value)));
      }
      return builder.build();
    }
    String json;
    if (Objects.nonNull(context.getBody())) {
      json = ContractJson.write(context.getBody());
    } else if (isNotBlank(context.getRawBody())) {
      json = context.getRawBody();
    } else {
      json = "";
    }
    return RequestBody.create(JSON_MEDIA_TYPE, json);
  }

  private MediaType resolveMediaType(HttpContext context, MediaType fallback) {
    if (Objects.isNull(context.getHeaders())) {
      return fallback;
    }
    for (Map.Entry<String, String> entry : context.getHeaders().entrySet()) {
      if ("Content-Type".equalsIgnoreCase(entry.getKey()) && isNotBlank(entry.getValue())) {
        MediaType mediaType = MediaType.parse(entry.getValue());
        if (Objects.nonNull(mediaType)) {
          return mediaType;
        }
      }
    }
    return fallback;
  }

  private static boolean isSkippedHeader(String name) {
    String normalized = name.trim().toLowerCase(Locale.ROOT);
    return "content-type".equals(normalized) || "content-length".equals(normalized)
        || "host".equals(normalized);
  }

  private static boolean isSnapshotSkippedHeader(String name) {
    String normalized = name.trim().toLowerCase(Locale.ROOT);
    return "content-length".equals(normalized) || "host".equals(normalized);
  }

  private static String describeError(Exception e) {
    String message = e.getMessage();
    if (isBlank(message)) {
      return e.getClass().getSimpleName();
    }
    return message;
  }

  private static String truncate(String text) {
    if (Objects.isNull(text) || text.length() <= MAX_RESPONSE_LENGTH) {
      return text;
    }
    return text.substring(0, MAX_RESPONSE_LENGTH) + "\n...(已截断)";
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }

  private static boolean isNotBlank(String value) {
    return !isBlank(value);
  }

  private static final class HttpResult {

    private int status;

    private String statusText;

    private Map<String, String> headers;

    private String body;
  }
}
