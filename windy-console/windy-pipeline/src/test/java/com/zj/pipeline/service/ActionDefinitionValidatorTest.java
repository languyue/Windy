package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.repository.pipeline.IActionEnvQueryRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Action v2 定义校验规则回归：环境存在性、鉴权凭据引用、键值/表单/轮询/编排参数/响应提取/断言配置。
 *
 * @author guyuelan
 */
public class ActionDefinitionValidatorTest {

  private IActionEnvQueryRepository envQueryRepository;
  private ActionDefinitionValidator validator;

  @BeforeEach
  void setUp() {
    envQueryRepository = mock(IActionEnvQueryRepository.class);
    validator = new ActionDefinitionValidator(envQueryRepository);
  }

  @Test
  void validateShouldRejectNullOrBlankDefinition() {
    assertInvalid("定义不能为空", null);

    ActionDefinition noEnv = validDefinition();
    noEnv.setEnvId(null);
    assertInvalid("调用环境不能为空", noEnv);

    ActionDefinition blankEnv = validDefinition();
    blankEnv.setEnvId("   ");
    assertInvalid("调用环境不能为空", blankEnv);
  }

  @Test
  void validateShouldRejectMissingEnvWithoutLoadingVariables() {
    ActionDefinition definition = validDefinition();
    ApiException exception = assertThrows(ApiException.class,
        () -> validator.validate(definition));
    assertEquals("Pipeline.000063", exception.getCode());
    assertEquals("调用环境不存在", exception.getMessage());
    assertEquals(404, exception.getHttpStatus());
    verify(envQueryRepository, never()).getVariables(anyString());
  }

  @Test
  void validateShouldTrimEnvIdAndReturnOriginalEnvVarsList() {
    when(envQueryRepository.getEnv("env-1")).thenReturn(new ActionEnvBO());
    List<ActionEnvVarBO> vars = Collections.singletonList(var("TOKEN", "value"));
    when(envQueryRepository.getVariables("env-1")).thenReturn(vars);
    ActionDefinition definition = validDefinition();
    definition.setEnvId("  env-1  ");

    List<ActionEnvVarBO> result = validator.validate(definition);

    assertSame(vars, result);
    assertEquals(1, result.size());
  }

  @Test
  void validateShouldTreatNullVariablesAsEmptyList() {
    when(envQueryRepository.getEnv("env-1")).thenReturn(new ActionEnvBO());
    when(envQueryRepository.getVariables("env-1")).thenReturn(null);

    List<ActionEnvVarBO> result = validator.validate(validDefinition());

    assertTrue(result.isEmpty());
  }

  @Test
  void validateShouldDefaultBlankAuthTypeToNone() {
    givenEnv();
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType(null);
    definition.getRequest().setAuth(null);

    List<ActionEnvVarBO> result = validator.validate(definition);

    assertEquals(0, result.size());
  }

  @Test
  void validateShouldRejectMissingRequest() {
    givenEnv();
    ActionDefinition definition = validDefinition();
    definition.setRequest(null);

    assertInvalid("请求配置不能为空", definition);
  }

  @Test
  void validateShouldRejectInvalidMethodAndBlankUrl() {
    givenEnv();

    ActionDefinition blankMethod = validDefinition();
    blankMethod.getRequest().setMethod("  ");
    assertInvalid("请求方式不能为空", blankMethod);

    ActionDefinition unsupported = validDefinition();
    unsupported.getRequest().setMethod("trace");
    assertInvalid("不支持的请求方式：trace", unsupported);

    ActionDefinition blankUrl = validDefinition();
    blankUrl.getRequest().setUrl(" ");
    assertInvalid("请求地址不能为空", blankUrl);
  }

  @Test
  void validateShouldRejectUnsupportedAuthTypeAndMissingAuthConfig() {
    givenEnv();

    ActionDefinition unsupported = validDefinition();
    unsupported.getRequest().setAuthType("digest");
    assertInvalid("不支持的鉴权方式：digest", unsupported);

    ActionDefinition missing = validDefinition();
    missing.getRequest().setAuthType("bearer");
    missing.getRequest().setAuth(null);
    assertInvalid("请配置鉴权参数", missing);
  }

  @Test
  void validateShouldValidateBearerAuth() {
    givenEnv("TOKEN");

    assertInvalid("Bearer Token不能为空", bearerDefinition(" "));
    assertInvalid("Bearer Token必须使用 ${变量名} 引用调用环境中的变量",
        bearerDefinition("plain-token"));
    assertInvalid("Bearer Token必须使用 ${变量名} 引用调用环境中的变量",
        bearerDefinition("prefix-${TOKEN}"));
    assertInvalid("Bearer Token引用的环境变量不存在：MISSING", bearerDefinition("${MISSING}"));

    ActionDefinition valid = bearerDefinition(" ${TOKEN} ");
    valid.getRequest().setAuthType("BEARER");
    assertEquals(1, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateApiKeyAuth() {
    givenEnv("HEADER_NAME", "KEY");

    ActionDefinition invalidIn = apiKeyDefinition("cookie", "X-Key", "${KEY}");
    assertInvalid("API Key 位置不合法：cookie", invalidIn);

    ActionDefinition blankName = apiKeyDefinition("query", "  ", "${KEY}");
    assertInvalid("API Key 参数名不能为空", blankName);

    ActionDefinition missingNameRef = apiKeyDefinition(null, "X-${NOPE}", "${KEY}");
    assertInvalid("API Key 参数名引用的环境变量不存在：NOPE", missingNameRef);

    ActionDefinition literalValue = apiKeyDefinition("header", "X-${HEADER_NAME}", "literal");
    assertInvalid("API Key必须使用 ${变量名} 引用调用环境中的变量", literalValue);

    ActionDefinition missingValueRef = apiKeyDefinition("header", "X-Key", "${NOPE}");
    assertInvalid("API Key引用的环境变量不存在：NOPE", missingValueRef);

    ActionDefinition valid = apiKeyDefinition("Query", "X-Key", " ${KEY} ");
    assertEquals(2, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateBasicAuth() {
    givenEnv("USER", "PWD");

    ActionDefinition blankUsername = basicDefinition(" ", "${PWD}");
    assertInvalid("Basic 用户名不能为空", blankUsername);

    ActionDefinition missingUserRef = basicDefinition("admin-${NOPE}", "${PWD}");
    assertInvalid("Basic 用户名引用的环境变量不存在：NOPE", missingUserRef);

    ActionDefinition literalPassword = basicDefinition("admin", "secret");
    assertInvalid("Basic 密码必须使用 ${变量名} 引用调用环境中的变量", literalPassword);

    ActionDefinition missingPasswordRef = basicDefinition("admin", "${NOPE}");
    assertInvalid("Basic 密码引用的环境变量不存在：NOPE", missingPasswordRef);

    ActionDefinition valid = basicDefinition("${USER}-admin", " ${PWD} ");
    assertEquals(2, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateOAuth2Auth() {
    givenEnv("URL", "CID", "SECRET", "SCOPE");

    ActionDefinition blankUrl = oauth2Definition(" ", "client", "${SECRET}", null);
    assertInvalid("OAuth2 Token 地址不能为空", blankUrl);

    ActionDefinition missingUrlRef = oauth2Definition("${NOPE}", "client", "${SECRET}", null);
    assertInvalid("OAuth2 Token 地址引用的环境变量不存在：NOPE", missingUrlRef);

    ActionDefinition blankClientId = oauth2Definition("https://auth/token", " ", "${SECRET}", null);
    assertInvalid("OAuth2 ClientId 不能为空", blankClientId);

    ActionDefinition missingClientIdRef = oauth2Definition("https://auth/token", "id-${NOPE}",
        "${SECRET}", null);
    assertInvalid("OAuth2 ClientId引用的环境变量不存在：NOPE", missingClientIdRef);

    ActionDefinition literalSecret = oauth2Definition("https://auth/token", "client", "secret",
        null);
    assertInvalid("OAuth2 ClientSecret必须使用 ${变量名} 引用调用环境中的变量", literalSecret);

    ActionDefinition missingSecretRef = oauth2Definition("https://auth/token", "client",
        "${NOPE}", null);
    assertInvalid("OAuth2 ClientSecret引用的环境变量不存在：NOPE", missingSecretRef);

    ActionDefinition missingScopeRef = oauth2Definition("https://auth/token", "client", "${SECRET}",
        "read ${NOPE}");
    assertInvalid("OAuth2 Scope引用的环境变量不存在：NOPE", missingScopeRef);

    ActionDefinition valid = oauth2Definition("${URL}", "client-${CID}", " ${SECRET} ",
        "read ${SCOPE}");
    assertEquals(4, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateAkSkAuth() {
    givenEnv("AK", "SK");

    ActionDefinition blankAk = akSkDefinition(" ", "${SK}", null);
    assertInvalid("AccessKey 不能为空", blankAk);

    ActionDefinition missingAkRef = akSkDefinition("${NOPE}", "${SK}", null);
    assertInvalid("AccessKey引用的环境变量不存在：NOPE", missingAkRef);

    ActionDefinition literalSk = akSkDefinition("${AK}", "secret", null);
    assertInvalid("SecretKey必须使用 ${变量名} 引用调用环境中的变量", literalSk);

    ActionDefinition missingSkRef = akSkDefinition("${AK}", "${NOPE}", null);
    assertInvalid("SecretKey引用的环境变量不存在：NOPE", missingSkRef);

    ActionDefinition badAlgorithm = akSkDefinition("${AK}", "${SK}", "MD5");
    assertInvalid("不支持的签名算法：MD5", badAlgorithm);

    ActionDefinition valid = akSkDefinition("${AK}", " ${SK} ", " hmac-sha1 ");
    assertEquals(2, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateKeyValueParams() {
    givenEnv();

    ActionDefinition valid = validDefinition();
    valid.getRequest().setPathParams(Arrays.asList(null, kv(" ", " "), kv(" id ", "1")));
    valid.getRequest().setQuery(Collections.singletonList(kv("page", "1")));
    valid.getRequest().setHeaders(Collections.singletonList(kv("X-Trace", "${TRACE}")));
    assertEquals(0, validator.validate(valid).size());

    ActionDefinition blankPathName = validDefinition();
    blankPathName.getRequest().setPathParams(Collections.singletonList(kv(" ", "1")));
    assertInvalid("Path 参数名称不能为空", blankPathName);

    ActionDefinition blankQueryName = validDefinition();
    blankQueryName.getRequest().setQuery(Collections.singletonList(kv(null, "1")));
    assertInvalid("Query 参数名称不能为空", blankQueryName);

    ActionDefinition blankHeaderName = validDefinition();
    blankHeaderName.getRequest().setHeaders(Collections.singletonList(kv("", "1")));
    assertInvalid("请求头名称不能为空", blankHeaderName);

    ActionDefinition duplicatePath = validDefinition();
    duplicatePath.getRequest().setPathParams(Arrays.asList(kv("id", "1"), kv(" id ", "2")));
    assertInvalid("Path 参数名称重复：id", duplicatePath);

    ActionDefinition duplicateQuery = validDefinition();
    duplicateQuery.getRequest().setQuery(Arrays.asList(kv("a", "1"), kv("a", "2")));
    assertInvalid("Query 参数名称重复：a", duplicateQuery);

    ActionDefinition duplicateHeader = validDefinition();
    duplicateHeader.getRequest().setHeaders(Arrays.asList(kv("X-A", "1"), kv(" X-A ", "2")));
    assertInvalid("请求头名称重复：X-A", duplicateHeader);
  }

  @Test
  void validateShouldValidateFormFields() {
    givenEnv();

    ActionDefinition valid = validDefinition();
    valid.getRequest().setFormFields(Arrays.asList(null, field(" ", " "), field(" file ", "a")));
    assertEquals(0, validator.validate(valid).size());

    ActionDefinition blankName = validDefinition();
    blankName.getRequest().setFormFields(Collections.singletonList(field(" ", "a")));
    assertInvalid("表单字段名称不能为空", blankName);

    ActionDefinition duplicate = validDefinition();
    duplicate.getRequest().setFormFields(Arrays.asList(field("file", "a"), field(" file ", "b")));
    assertInvalid("表单字段名称重复：file", duplicate);
  }

  @Test
  void validateShouldValidatePollBasics() {
    givenEnv();

    ActionDefinition disabled = validDefinition();
    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.FALSE);
    disabled.getRequest().setPoll(poll);
    assertEquals(0, validator.validate(disabled).size());

    ActionDefinition noFlag = validDefinition();
    noFlag.getRequest().setPoll(new ActionDefinition.PollConfig());
    assertEquals(0, validator.validate(noFlag).size());

    ActionDefinition blankUrl = validDefinition();
    ActionDefinition.PollConfig blankUrlPoll = pollConfig();
    blankUrlPoll.setUrl(" ");
    blankUrl.getRequest().setPoll(blankUrlPoll);
    assertInvalid("状态查询地址不能为空", blankUrl);

    ActionDefinition blankCompareKey = validDefinition();
    ActionDefinition.PollConfig blankKeyPoll = pollConfig();
    blankKeyPoll.setCompareKey(null);
    blankCompareKey.getRequest().setPoll(blankKeyPoll);
    assertInvalid("状态查询断言字段不能为空", blankCompareKey);

    ActionDefinition blankOperator = validDefinition();
    ActionDefinition.PollConfig blankOperatorPoll = pollConfig();
    blankOperatorPoll.setOperator(" ");
    blankOperator.getRequest().setPoll(blankOperatorPoll);
    assertInvalid("状态查询操作符不能为空", blankOperator);

    ActionDefinition invalidOperator = validDefinition();
    ActionDefinition.PollConfig invalidOperatorPoll = pollConfig();
    invalidOperatorPoll.setOperator("like");
    invalidOperator.getRequest().setPoll(invalidOperatorPoll);
    assertInvalid("状态查询操作符不合法：like", invalidOperator);

    ActionDefinition valid = validDefinition();
    valid.getRequest().setPoll(pollConfig());
    assertEquals(0, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidatePollAdvancedOptionsOnlyWhenAdvanced() {
    givenEnv();

    ActionDefinition badInterval = validDefinition();
    ActionDefinition.PollConfig intervalPoll = pollConfig();
    intervalPoll.setAdvanced(Boolean.TRUE);
    intervalPoll.setIntervalSec(0);
    badInterval.getRequest().setPoll(intervalPoll);
    assertInvalid("轮询间隔必须大于 0", badInterval);

    ActionDefinition badTimeout = validDefinition();
    ActionDefinition.PollConfig timeoutPoll = pollConfig();
    timeoutPoll.setAdvanced(Boolean.TRUE);
    timeoutPoll.setTimeoutSec(0);
    badTimeout.getRequest().setPoll(timeoutPoll);
    assertInvalid("轮询超时必须大于 0", badTimeout);

    ActionDefinition badBackoff = validDefinition();
    ActionDefinition.PollConfig backoffPoll = pollConfig();
    backoffPoll.setAdvanced(Boolean.TRUE);
    backoffPoll.setBackoff("linear");
    badBackoff.getRequest().setPoll(backoffPoll);
    assertInvalid("轮询退避策略不合法：linear", badBackoff);

    ActionDefinition legacy = validDefinition();
    ActionDefinition.PollConfig legacyPoll = pollConfig();
    legacyPoll.setAdvanced(Boolean.FALSE);
    legacyPoll.setIntervalSec(0);
    legacyPoll.setTimeoutSec(0);
    legacyPoll.setBackoff("linear");
    legacy.getRequest().setPoll(legacyPoll);
    assertEquals(0, validator.validate(legacy).size());

    ActionDefinition valid = validDefinition();
    ActionDefinition.PollConfig advancedPoll = pollConfig();
    advancedPoll.setAdvanced(Boolean.TRUE);
    advancedPoll.setIntervalSec(5);
    advancedPoll.setTimeoutSec(60);
    advancedPoll.setBackoff("Exponential");
    valid.getRequest().setPoll(advancedPoll);
    assertEquals(0, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateInputs() {
    givenEnv("TOKEN");

    ActionDefinition nullItem = validDefinition();
    nullItem.setInputs(Collections.singletonList(null));
    assertEquals(1, validator.validate(nullItem).size());

    ActionDefinition blankKey = validDefinition();
    blankKey.setInputs(Collections.singletonList(input("  ")));
    assertInvalid("编排参数名不能为空", blankKey);

    ActionDefinition invalidKey = validDefinition();
    invalidKey.setInputs(Collections.singletonList(input("1abc")));
    assertInvalid("编排参数名不合法：1abc", invalidKey);

    ActionDefinition duplicate = validDefinition();
    duplicate.setInputs(Arrays.asList(input("orderId"), input(" orderId ")));
    assertInvalid("编排参数重名：orderId", duplicate);

    ActionDefinition conflict = validDefinition();
    conflict.setInputs(Collections.singletonList(input("TOKEN")));
    assertInvalid("编排参数与环境变量重名：TOKEN", conflict);

    ActionDefinition valid = validDefinition();
    valid.setInputs(Arrays.asList(input("orderId"), input("limit_count")));
    assertEquals(1, validator.validate(valid).size());
  }

  @Test
  void validateShouldValidateExtracts() {
    givenEnv("TOKEN");
    ActionDefinition withInput = validDefinition();
    withInput.setInputs(Collections.singletonList(input("orderId")));

    ActionDefinition nullItem = validDefinition();
    nullItem.setExtracts(Collections.singletonList(null));
    assertEquals(1, validator.validate(nullItem).size());

    ActionDefinition blankName = validDefinition();
    blankName.setExtracts(Collections.singletonList(extract(" ", "$.data")));
    assertInvalid("响应提取变量名不能为空", blankName);

    ActionDefinition invalidName = validDefinition();
    invalidName.setExtracts(Collections.singletonList(extract("bad-name", "$.data")));
    assertInvalid("响应提取变量名不合法：bad-name", invalidName);

    ActionDefinition duplicate = validDefinition();
    duplicate.setExtracts(Arrays.asList(extract("resultId", "$.a"), extract(" resultId ", "$.b")));
    assertInvalid("响应提取变量重名：resultId", duplicate);

    ActionDefinition envConflict = validDefinition();
    envConflict.setExtracts(Collections.singletonList(extract("TOKEN", "$.data")));
    assertInvalid("响应提取变量与环境变量重名：TOKEN", envConflict);

    ActionDefinition inputConflict = validDefinition();
    inputConflict.setInputs(Collections.singletonList(input("orderId")));
    inputConflict.setExtracts(Collections.singletonList(extract("orderId", "$.data")));
    assertInvalid("响应提取变量与编排参数重名：orderId", inputConflict);

    ActionDefinition blankPath = validDefinition();
    blankPath.setExtracts(Collections.singletonList(extract("resultId", " ")));
    assertInvalid("响应提取路径不能为空：resultId", blankPath);

    ActionDefinition invalidSource = validDefinition();
    ActionDefinition.ExtractDef badSource = extract("resultId", "$.data");
    badSource.setSource("header");
    invalidSource.setExtracts(Collections.singletonList(badSource));
    assertInvalid("响应提取来源不合法：header", invalidSource);

    ActionDefinition valid = validDefinition();
    ActionDefinition.ExtractDef pollExtract = extract("pollResult", "$.data");
    pollExtract.setSource("Poll");
    ActionDefinition.ExtractDef triggerExtract = extract("triggerResult", "$.data");
    triggerExtract.setSource("trigger");
    ActionDefinition.ExtractDef noSource = extract("rawResult", "$.data");
    valid.setExtracts(Arrays.asList(pollExtract, triggerExtract, noSource));
    assertEquals(1, validator.validate(valid).size());
    assertEquals(1, validator.validate(withInput).size());
  }

  @Test
  void validateShouldValidateAssertions() {
    givenEnv();

    ActionDefinition nullItem = validDefinition();
    nullItem.setAssertions(Collections.singletonList(null));
    assertEquals(0, validator.validate(nullItem).size());

    ActionDefinition blankKey = validDefinition();
    blankKey.setAssertions(Collections.singletonList(assertion(" ", "=")));
    assertInvalid("断言字段不能为空", blankKey);

    ActionDefinition blankOperator = validDefinition();
    blankOperator.setAssertions(Collections.singletonList(assertion("code", " ")));
    assertInvalid("断言操作符不能为空", blankOperator);

    ActionDefinition invalidOperator = validDefinition();
    invalidOperator.setAssertions(Collections.singletonList(assertion("code", "contains")));
    assertInvalid("断言操作符不合法：contains", invalidOperator);

    ActionDefinition valid = validDefinition();
    valid.setAssertions(Arrays.asList(assertion("code", "="), assertion("total", ">="),
        assertion("items", " json_list_equal ")));
    assertEquals(0, validator.validate(valid).size());
  }

  @Test
  void validateShouldPassFullyConfiguredDefinition() {
    givenEnv("TOKEN", "HOST");
    ActionDefinition definition = validDefinition();
    definition.setEnvId("env-1");
    ActionDefinition.RequestConfig request = definition.getRequest();
    request.setMethod("post");
    request.setUrl("https://${HOST}/v1/orders");
    request.setAuthType("bearer");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setTokenRef("${TOKEN}");
    request.setAuth(auth);
    request.setHeaders(Collections.singletonList(kv("X-Trace", "trace-1")));
    request.setPoll(pollConfig());
    definition.setInputs(Collections.singletonList(input("orderId")));
    definition.setExtracts(Collections.singletonList(extract("resultId", "$.data.id")));
    definition.setAssertions(Collections.singletonList(assertion("code", "=")));

    List<ActionEnvVarBO> result = validator.validate(definition);

    assertEquals(2, result.size());
  }

  private void givenEnv(String... keys) {
    when(envQueryRepository.getEnv("env-1")).thenReturn(new ActionEnvBO());
    List<ActionEnvVarBO> vars = new ArrayList<>();
    for (String key : keys) {
      vars.add(var(key, "value"));
    }
    when(envQueryRepository.getVariables("env-1")).thenReturn(vars);
  }

  private ActionEnvVarBO var(String key, String value) {
    ActionEnvVarBO var = new ActionEnvVarBO();
    var.setVarKey(key);
    var.setVarValue(value);
    return var;
  }

  private void assertInvalid(String detail, ActionDefinition definition) {
    ApiException exception = assertThrows(ApiException.class,
        () -> validator.validate(definition));
    assertEquals("Pipeline.000061", exception.getCode());
    assertEquals("Action 定义不合法：" + detail, exception.getMessage());
    assertEquals(400, exception.getHttpStatus());
  }

  private ActionDefinition validDefinition() {
    ActionDefinition definition = new ActionDefinition();
    definition.setEnvId("env-1");
    ActionDefinition.RequestConfig request = new ActionDefinition.RequestConfig();
    request.setMethod("GET");
    request.setUrl("https://api.example.com/v1/orders");
    request.setAuthType("none");
    definition.setRequest(request);
    return definition;
  }

  private ActionDefinition bearerDefinition(String tokenRef) {
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType("bearer");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setTokenRef(tokenRef);
    definition.getRequest().setAuth(auth);
    return definition;
  }

  private ActionDefinition apiKeyDefinition(String apiKeyIn, String apiKeyName,
      String apiKeyValue) {
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType("apikey");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setApiKeyIn(apiKeyIn);
    auth.setApiKeyName(apiKeyName);
    auth.setApiKeyValue(apiKeyValue);
    definition.getRequest().setAuth(auth);
    return definition;
  }

  private ActionDefinition basicDefinition(String username, String passwordRef) {
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType("basic");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setUsername(username);
    auth.setPasswordRef(passwordRef);
    definition.getRequest().setAuth(auth);
    return definition;
  }

  private ActionDefinition oauth2Definition(String tokenUrl, String clientId,
      String clientSecret, String scope) {
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType("oauth2");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setOauthTokenUrl(tokenUrl);
    auth.setOauthClientId(clientId);
    auth.setOauthClientSecret(clientSecret);
    auth.setOauthScope(scope);
    definition.getRequest().setAuth(auth);
    return definition;
  }

  private ActionDefinition akSkDefinition(String akRef, String skRef, String algorithm) {
    ActionDefinition definition = validDefinition();
    definition.getRequest().setAuthType("aksk");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setAkRef(akRef);
    auth.setSkRef(skRef);
    auth.setSignAlgorithm(algorithm);
    definition.getRequest().setAuth(auth);
    return definition;
  }

  private ActionDefinition.KeyValue kv(String name, String value) {
    ActionDefinition.KeyValue kv = new ActionDefinition.KeyValue();
    kv.setName(name);
    kv.setValue(value);
    return kv;
  }

  private ActionDefinition.FormField field(String name, String value) {
    ActionDefinition.FormField field = new ActionDefinition.FormField();
    field.setName(name);
    field.setValue(value);
    return field;
  }

  private ActionDefinition.PollConfig pollConfig() {
    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.TRUE);
    poll.setUrl("https://api.example.com/v1/status");
    poll.setCompareKey("data.status");
    poll.setOperator("equal");
    return poll;
  }

  private ActionDefinition.InputDef input(String key) {
    ActionDefinition.InputDef input = new ActionDefinition.InputDef();
    input.setKey(key);
    return input;
  }

  private ActionDefinition.ExtractDef extract(String name, String path) {
    ActionDefinition.ExtractDef extract = new ActionDefinition.ExtractDef();
    extract.setName(name);
    extract.setPath(path);
    return extract;
  }

  private ActionDefinition.AssertionDef assertion(String compareKey, String operator) {
    ActionDefinition.AssertionDef assertion = new ActionDefinition.AssertionDef();
    assertion.setCompareKey(compareKey);
    assertion.setOperator(operator);
    return assertion;
  }
}
