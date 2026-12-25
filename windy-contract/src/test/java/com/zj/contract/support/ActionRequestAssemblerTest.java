package com.zj.contract.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.contract.model.pipeline.node.HttpContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.Test;

/**
 * Action v2 定义到运行期上下文的组装测试：变量优先级、请求构造、鉴权注入、Body 转换与轮询配置。
 *
 * @author guyuelan
 */
public class ActionRequestAssemblerTest {

  @Test
  void resolveVariablesShouldFollowPriorityOrder() {
    ActionDefinition definition = definition();
    definition.setEnvId("env-config");
    List<ActionDefinition.InputDef> inputs = new ArrayList<>();
    inputs.add(input("KEY", "input-value"));
    inputs.add(input("DERIVED", "${KEY}-suffix"));
    inputs.add(input("COUNT", 12));
    inputs.add(input("NO_DEFAULT", null));
    inputs.add(input(" ", "ignored"));
    definition.setInputs(inputs);

    List<ActionDefinition.KeyValue> pathParams = new ArrayList<>();
    pathParams.add(kv("pathId", "${KEY}-${COUNT}", null));
    pathParams.add(kv("blankPath", null, null));
    definition.getRequest().setPathParams(pathParams);

    List<ActionDefinition.KeyValue> query = new ArrayList<>();
    query.add(kv("queryEnabled", "enabled-${COUNT}", null));
    query.add(kv("queryDisabled", "should-not-exist", Boolean.FALSE));
    definition.getRequest().setQuery(query);

    Map<String, String> envValues = new LinkedHashMap<>();
    envValues.put("KEY", "env-value");
    envValues.put(" ", "ignored");
    envValues.put("NULL_VALUE", null);

    Map<String, Object> overrideParams = new HashMap<>();
    overrideParams.put("KEY", "override-value");
    overrideParams.put("queryEnabled", "override-query");
    overrideParams.put(" ", "ignored");
    overrideParams.put(null, "ignored");

    Map<String, Object> variables = ActionRequestAssembler.resolveVariables(definition,
        overrideParams, envValues);

    assertEquals("override-value", variables.get("KEY"));
    assertEquals("env-value-suffix", variables.get("DERIVED"));
    assertEquals(12, variables.get("COUNT"));
    assertFalse(variables.containsKey("NO_DEFAULT"));
    assertFalse(variables.containsKey("NULL_VALUE"));
    assertEquals("env-value-12", variables.get("pathId"));
    assertFalse(variables.containsKey("blankPath"));
    assertEquals("override-query", variables.get("queryEnabled"));
    assertFalse(variables.containsKey("queryDisabled"));
    assertEquals("env-config", variables.get("envId"));
    assertFalse(variables.containsKey(" "));
    assertEquals(Arrays.asList("KEY", "DERIVED", "COUNT", "pathId", "queryEnabled", "envId"),
        new ArrayList<>(variables.keySet()));
  }

  @Test
  void resolveVariablesShouldKeepExistingEnvIdAndTolerateNullInputs() {
    ActionDefinition definition = definition();
    definition.setEnvId("env-config");
    Map<String, String> envValues = Collections.singletonMap("envId", "env-from-values");

    Map<String, Object> variables = ActionRequestAssembler.resolveVariables(definition, null,
        envValues);

    assertEquals("env-from-values", variables.get("envId"));

    Map<String, Object> empty = ActionRequestAssembler.resolveVariables(null, null, null);
    assertTrue(empty.isEmpty());
  }

  @Test
  void assembleShouldHandleNullDefinitionWithDefaults() {
    ActionRequestAssembler.Assembled assembled = ActionRequestAssembler.assemble(null, null, null,
        null);

    HttpContext request = assembled.getRequest();
    assertEquals("POST", request.getMethod());
    assertEquals("json", request.getBodyType());
    assertEquals("", request.getUrl());
    assertTrue(request.getHeaders().isEmpty());
    assertNull(request.getBody());
    assertNull(request.getRawBody());
    assertEquals(Boolean.FALSE, request.getInjectRecordId());
    assertTrue(request.getExtracts().isEmpty());
    assertNull(request.getScript());

    RefreshContext refresh = assembled.getRefresh();
    assertNull(refresh.getUrl());
    assertNull(refresh.getMethod());
    assertTrue(refresh.getExtracts().isEmpty());
  }

  @Test
  void assembleShouldResolveUrlAndAppendEnabledQueryParams() {
    ActionDefinition definition = definition();
    definition.getRequest().setMethod("get");
    definition.getRequest().setUrl("https://${host}/api/items");
    List<ActionDefinition.KeyValue> query = new ArrayList<>();
    query.add(kv("name", "a b", null));
    query.add(kv("city", "北京", Boolean.TRUE));
    query.add(kv("disabled", "x", Boolean.FALSE));
    query.add(kv(" ", "blank-name", null));
    query.add(kv("nullValue", null, null));
    definition.getRequest().setQuery(query);

    Map<String, String> envValues = new HashMap<>();
    envValues.put("host", "example.com");
    HttpContext request = ActionRequestAssembler.assemble(definition, null, envValues, null)
        .getRequest();

    assertEquals("GET", request.getMethod());
    assertEquals("https://example.com/api/items?name=a+b&city=%E5%8C%97%E4%BA%AC&nullValue=",
        request.getUrl());
  }

  @Test
  void assembleShouldAppendQueryWithExistingQueryString() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com/api?a=1&");
    List<ActionDefinition.KeyValue> query = new ArrayList<>();
    query.add(kv("b", "2", null));
    definition.getRequest().setQuery(query);

    HttpContext request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertEquals("https://example.com/api?a=1&b=2", request.getUrl());

    definition.getRequest().setUrl("https://example.com/api?a=1");
    request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertEquals("https://example.com/api?a=1&b=2", request.getUrl());

    definition.getRequest().setUrl("https://example.com/api?");
    request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertEquals("https://example.com/api?b=2", request.getUrl());
  }

  @Test
  void assembleShouldFilterHeadersAndResolvePlaceholders() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    List<ActionDefinition.KeyValue> headers = new ArrayList<>();
    headers.add(kv("X-Env", "${env}", null));
    headers.add(kv("X-Null", null, null));
    headers.add(kv("X-Disabled", "no", Boolean.FALSE));
    headers.add(kv(" ", "blank", null));
    definition.getRequest().setHeaders(headers);

    Map<String, String> envValues = Collections.singletonMap("env", "prod");
    HttpContext request = ActionRequestAssembler.assemble(definition, null, envValues, null)
        .getRequest();

    assertEquals(2, request.getHeaders().size());
    assertEquals("prod", request.getHeaders().get("X-Env"));
    assertEquals("", request.getHeaders().get("X-Null"));
    assertFalse(request.getHeaders().containsKey("X-Disabled"));
  }

  @Test
  void assembleShouldInjectBearerAuth() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setAuthType("Bearer");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setTokenRef("${TOKEN}");
    definition.getRequest().setAuth(auth);

    HttpContext request = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("TOKEN", "abc"), null).getRequest();
    assertEquals("Bearer abc", request.getHeaders().get("Authorization"));

    auth.setTokenRef(null);
    request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertFalse(request.getHeaders().containsKey("Authorization"));
  }

  @Test
  void assembleShouldInjectApiKeyInHeaderAndQuery() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com/api");
    definition.getRequest().setAuthType("apikey");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setApiKeyValue("${KEY}");
    definition.getRequest().setAuth(auth);
    Map<String, String> envValues = Collections.singletonMap("KEY", "key-value");

    HttpContext request = ActionRequestAssembler.assemble(definition, null, envValues, null)
        .getRequest();
    assertEquals("key-value", request.getHeaders().get("X-API-Key"));

    auth.setApiKeyName("X-Custom-Key");
    request = ActionRequestAssembler.assemble(definition, null, envValues, null).getRequest();
    assertEquals("key-value", request.getHeaders().get("X-Custom-Key"));

    auth.setApiKeyIn("query");
    auth.setApiKeyName(null);
    request = ActionRequestAssembler.assemble(definition, null, envValues, null).getRequest();
    assertFalse(request.getHeaders().containsKey("X-API-Key"));
    assertEquals("https://example.com/api?api_key=key-value", request.getUrl());

    auth.setApiKeyName("${KEY_NAME}");
    Map<String, String> queryEnv = new HashMap<>(envValues);
    queryEnv.put("KEY_NAME", "custom_key");
    request = ActionRequestAssembler.assemble(definition, null, queryEnv, null).getRequest();
    assertEquals("https://example.com/api?custom_key=key-value", request.getUrl());
  }

  @Test
  void assembleShouldInjectBasicAuth() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setAuthType("basic");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setUsername("user");
    auth.setPasswordRef("${PASSWORD}");
    definition.getRequest().setAuth(auth);

    HttpContext request = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("PASSWORD", "pwd"), null).getRequest();

    String expected = "Basic " + Base64.getEncoder()
        .encodeToString("user:pwd".getBytes(StandardCharsets.UTF_8));
    assertEquals(expected, request.getHeaders().get("Authorization"));
  }

  @Test
  void assembleShouldInjectOAuth2TokenWhenPresent() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setAuthType("oauth2");
    definition.getRequest().setAuth(new ActionDefinition.AuthConfig());

    HttpContext withToken = ActionRequestAssembler.assemble(definition, null, null, "access-token")
        .getRequest();
    assertEquals("Bearer access-token", withToken.getHeaders().get("Authorization"));

    HttpContext withoutToken = ActionRequestAssembler.assemble(definition, null, null, " ")
        .getRequest();
    assertFalse(withoutToken.getHeaders().containsKey("Authorization"));
  }

  @Test
  void assembleShouldInjectAkskSignature() throws Exception {
    ActionDefinition definition = definition();
    definition.getRequest().setMethod("post");
    definition.getRequest().setUrl("https://example.com/order");
    definition.getRequest().setAuthType("aksk");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setAkRef("${AK}");
    auth.setSkRef("${SK}");
    definition.getRequest().setAuth(auth);
    Map<String, String> envValues = new HashMap<>();
    envValues.put("AK", "ak-value");
    envValues.put("SK", "sk-value");

    HttpContext request = ActionRequestAssembler.assemble(definition, null, envValues, null)
        .getRequest();

    String timestamp = request.getHeaders().get("X-Sign-Timestamp");
    assertNotNull(timestamp);
    String expectedSignature = hmac("HmacSHA256", "sk-value",
        "POST\nhttps://example.com/order\n" + timestamp);
    assertEquals("HMAC-SHA256 Credential=ak-value, Signature=" + expectedSignature,
        request.getHeaders().get("Authorization"));
  }

  @Test
  void assembleShouldUseCustomAkskAlgorithm() {
    ActionDefinition definition = definition();
    definition.getRequest().setMethod("get");
    definition.getRequest().setUrl("https://example.com/order");
    definition.getRequest().setAuthType("aksk");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setAkRef("ak");
    auth.setSkRef("sk");
    auth.setSignAlgorithm("Hmac-SHA512");
    definition.getRequest().setAuth(auth);

    HttpContext request = ActionRequestAssembler.assemble(definition, null, null, null)
        .getRequest();

    String authorization = request.getHeaders().get("Authorization");
    assertTrue(authorization.startsWith("Hmac-SHA512 Credential=ak, Signature="));
    assertEquals(128, authorization.substring(authorization.indexOf("Signature=") + 10).length());
  }

  @Test
  void assembleShouldResolveJsonBodyRecursivelyAndFallbackToRaw() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setBodyType("json");
    definition.getRequest().setBodyJson(
        "{\"user\":\"${user}\",\"list\":[\"${user}\",1],\"nested\":{\"key\":\"${missing}\"}}");

    HttpContext request = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("user", "alice"), null).getRequest();

    assertEquals("json", request.getBodyType());
    assertEquals("alice", request.getBody().get("user"));
    assertEquals(Arrays.asList("alice", 1), request.getBody().get("list"));
    @SuppressWarnings("unchecked")
    Map<String, Object> nested = (Map<String, Object>) request.getBody().get("nested");
    assertEquals("${missing}", nested.get("key"));
    assertNull(request.getRawBody());

    definition.getRequest().setBodyJson("[1,2]");
    request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertNull(request.getBody());
    assertEquals("[1,2]", request.getRawBody());

    definition.getRequest().setBodyJson(" ");
    request = ActionRequestAssembler.assemble(definition, null, null, null).getRequest();
    assertNull(request.getBody());
    assertNull(request.getRawBody());
  }

  @Test
  void assembleShouldResolveRawAndFormBody() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setBodyType("RAW");
    definition.getRequest().setBodyRaw("hello ${user}");

    HttpContext rawRequest = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("user", "alice"), null).getRequest();
    assertEquals("hello alice", rawRequest.getRawBody());
    assertNull(rawRequest.getBody());

    definition.getRequest().setBodyType("form-data");
    List<ActionDefinition.FormField> fields = new ArrayList<>();
    fields.add(formField(" a ", "${user}"));
    fields.add(formField("b", null));
    fields.add(formField(" ", "ignored"));
    definition.getRequest().setFormFields(fields);

    HttpContext formRequest = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("user", "alice"), null).getRequest();
    assertEquals("alice", formRequest.getBody().get("a"));
    assertTrue(formRequest.getBody().containsKey("b"));
    assertNull(formRequest.getBody().get("b"));
    assertFalse(formRequest.getBody().containsKey(" "));

    definition.getRequest().setBodyType("x-www-form-urlencoded");
    HttpContext urlEncoded = ActionRequestAssembler.assemble(definition, null,
        Collections.singletonMap("user", "alice"), null).getRequest();
    assertEquals("alice", urlEncoded.getBody().get("a"));
  }

  @Test
  void assembleShouldSplitExtractsBySourceAndControlScript() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    List<ActionDefinition.ExtractDef> extracts = new ArrayList<>();
    extracts.add(extract("triggerId", "data.id", null));
    extracts.add(extract("pollStatus", "data.status", "poll"));
    extracts.add(extract("triggerToken", "data.token", " trigger "));
    extracts.add(extract(null, "data.skip", "trigger"));
    extracts.add(extract("blankPath", " ", "trigger"));
    definition.setExtracts(extracts);
    definition.setScriptEnabled(Boolean.FALSE);
    definition.setScript("return 1");

    ActionRequestAssembler.Assembled assembled = ActionRequestAssembler.assemble(definition, null,
        null, null);

    assertEquals(Arrays.asList("triggerId", "triggerToken"), extractNames(assembled.getRequest().getExtracts()));
    assertEquals(Collections.singletonList("pollStatus"), extractNames(assembled.getRefresh().getExtracts()));
    assertNull(assembled.getRequest().getScript());

    definition.setScriptEnabled(Boolean.TRUE);
    assembled = ActionRequestAssembler.assemble(definition, null, null, null);
    assertEquals("return 1", assembled.getRequest().getScript());
  }

  @Test
  void assembleWithoutEnabledPollShouldOnlyExposePollExtracts() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.setExtracts(Collections.singletonList(extract("pollStatus", "status", "poll")));

    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.FALSE);
    poll.setUrl("https://example.com/poll");
    definition.getRequest().setPoll(poll);

    RefreshContext refresh = ActionRequestAssembler.assemble(definition, null, null, null).getRefresh();

    assertEquals(Collections.singletonList("pollStatus"), extractNames(refresh.getExtracts()));
    assertNull(refresh.getUrl());
    assertNull(refresh.getMethod());
    assertNull(refresh.getPollIntervalSeconds());
    assertNull(refresh.getPollTimeoutMs());
    assertNull(refresh.getPollBackoff());
  }

  @Test
  void assembleShouldBuildFixedPollContextByDefault() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    definition.getRequest().setHeaders(Collections.singletonList(kv("X-Token", "abc", null)));
    definition.getRequest().setAuthType("bearer");
    ActionDefinition.AuthConfig auth = new ActionDefinition.AuthConfig();
    auth.setTokenRef("${TOKEN}");
    definition.getRequest().setAuth(auth);

    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.TRUE);
    poll.setUrl("https://${host}/poll/${jobId}");
    poll.setCompareKey("data.status");
    poll.setValueType("string");
    poll.setOperator("equal");
    poll.setValue("${doneValue}");
    poll.setIntervalSec(30);
    poll.setTimeoutSec(120);
    poll.setBackoff("exponential");
    poll.setAdvanced(Boolean.FALSE);
    poll.setWaitForReady(Boolean.TRUE);
    definition.getRequest().setPoll(poll);

    Map<String, String> envValues = new HashMap<>();
    envValues.put("host", "example.com");
    envValues.put("TOKEN", "token");
    envValues.put("jobId", "42");
    envValues.put("doneValue", "success");

    RefreshContext refresh = ActionRequestAssembler.assemble(definition, null, envValues, null)
        .getRefresh();

    assertEquals("https://example.com/poll/42", refresh.getUrl());
    assertEquals("GET", refresh.getMethod());
    assertEquals("json", refresh.getBodyType());
    assertEquals(2, refresh.getHeaders().size());
    assertEquals("abc", refresh.getHeaders().get("X-Token"));
    assertEquals("Bearer token", refresh.getHeaders().get("Authorization"));

    CompareParameter loop = refresh.getLoopExpression();
    assertEquals("data.status", loop.getCompareKey());
    assertEquals("轮询条件", loop.getDescription());
    assertEquals("string", loop.getValueType());
    assertEquals("equal", loop.getOperator());
    assertEquals("success", loop.getValue());
    assertTrue(loop.isShowCompare());
    assertTrue(refresh.getLoopWaitReady());

    assertEquals(Integer.valueOf(5), refresh.getPollIntervalSeconds());
    assertEquals(Long.valueOf(3_600_000L), refresh.getPollTimeoutMs());
    assertEquals("fixed", refresh.getPollBackoff());
  }

  @Test
  void assembleShouldHonorAdvancedPollSettings() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.TRUE);
    poll.setMethod("put");
    poll.setUrl("https://example.com/poll");
    poll.setReuseAuth(Boolean.FALSE);
    poll.setCompareKey("status");
    poll.setOperator("equal");
    poll.setValue("done");
    poll.setAdvanced(Boolean.TRUE);
    poll.setIntervalSec(10);
    poll.setTimeoutSec(60);
    poll.setBackoff("ExpOnEnTiAl");
    definition.getRequest().setPoll(poll);

    RefreshContext refresh = ActionRequestAssembler.assemble(definition, null, null, null).getRefresh();

    assertEquals("PUT", refresh.getMethod());
    assertTrue(refresh.getHeaders().isEmpty());
    assertEquals(Integer.valueOf(10), refresh.getPollIntervalSeconds());
    assertEquals(Long.valueOf(60_000L), refresh.getPollTimeoutMs());
    assertEquals("exponential", refresh.getPollBackoff());
  }

  @Test
  void assembleShouldFallbackInvalidAdvancedPollSettings() {
    ActionDefinition definition = definition();
    definition.getRequest().setUrl("https://example.com");
    ActionDefinition.PollConfig poll = new ActionDefinition.PollConfig();
    poll.setEnabled(Boolean.TRUE);
    poll.setUrl("https://example.com/poll");
    poll.setReuseAuth(Boolean.TRUE);
    poll.setAdvanced(Boolean.TRUE);
    poll.setIntervalSec(0);
    poll.setTimeoutSec(-5);
    poll.setBackoff("linear");
    definition.getRequest().setPoll(poll);

    RefreshContext refresh = ActionRequestAssembler.assemble(definition, null, null, null).getRefresh();

    assertEquals(Integer.valueOf(5), refresh.getPollIntervalSeconds());
    assertEquals(Long.valueOf(3_600_000L), refresh.getPollTimeoutMs());
    assertEquals("fixed", refresh.getPollBackoff());
    assertFalse(refresh.getLoopWaitReady());
    assertTrue(refresh.getHeaders().isEmpty());
  }

  private ActionDefinition definition() {
    ActionDefinition definition = new ActionDefinition();
    definition.setRequest(new ActionDefinition.RequestConfig());
    return definition;
  }

  private ActionDefinition.InputDef input(String key, Object defaultValue) {
    ActionDefinition.InputDef input = new ActionDefinition.InputDef();
    input.setKey(key);
    input.setDefaultValue(defaultValue);
    return input;
  }

  private ActionDefinition.KeyValue kv(String name, String value, Boolean enabled) {
    ActionDefinition.KeyValue kv = new ActionDefinition.KeyValue();
    kv.setName(name);
    kv.setValue(value);
    kv.setEnabled(enabled);
    return kv;
  }

  private ActionDefinition.FormField formField(String name, String value) {
    ActionDefinition.FormField field = new ActionDefinition.FormField();
    field.setName(name);
    field.setValue(value);
    return field;
  }

  private ActionDefinition.ExtractDef extract(String name, String path, String source) {
    ActionDefinition.ExtractDef def = new ActionDefinition.ExtractDef();
    def.setName(name);
    def.setPath(path);
    def.setSource(source);
    return def;
  }

  private List<String> extractNames(List<ActionDefinition.ExtractDef> extracts) {
    List<String> names = new ArrayList<>();
    extracts.forEach(item -> names.add(item.getName()));
    return names;
  }

  private String hmac(String algorithm, String secret, String content) throws Exception {
    Mac mac = Mac.getInstance(algorithm);
    mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), algorithm));
    byte[] digest = mac.doFinal(content.getBytes(StandardCharsets.UTF_8));
    StringBuilder builder = new StringBuilder();
    for (byte item : digest) {
      builder.append(String.format("%02x", item));
    }
    return builder.toString();
  }
}
