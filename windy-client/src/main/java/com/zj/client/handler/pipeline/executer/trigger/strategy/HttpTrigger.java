package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.client.handler.feature.executor.compare.CompareOperator;
import com.zj.client.handler.feature.executor.compare.operator.CompareFactory;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.CompareResult;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.model.pipeline.CompareParameter;
import com.zj.contract.model.pipeline.node.HttpContext;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.support.PlaceholderResolver;
import com.zj.contract.support.ResponseValueExtractor;
import com.zj.contract.support.NodeContextKeys;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ExecuteException;
import com.zj.contract.support.json.ContractJson;
import lombok.extern.slf4j.Slf4j;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Http请求处理
 * @author guyuelan
 * @since 2022/5/24
 */
@Slf4j
@Component
public class HttpTrigger implements INodeTrigger<HttpContext> {
    public static final MediaType MEDIA_TYPE = MediaType.parse("application/json;charset=utf-8");
    private static final MediaType TEXT_MEDIA_TYPE = MediaType.parse("text/plain;charset=utf-8");
    public static final String RECORD_ID = "recordId";
    private static final String DEFAULT_METHOD = "POST";
    private static final String DEFAULT_QUERY_METHOD = "GET";
    private static final String DEFAULT_BODY_TYPE = "json";
    private static final String BODY_TYPE_NONE = "none";
    private static final String BODY_TYPE_RAW = "raw";
    private final OkHttpClient okHttpClient =
            new OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).connectTimeout(5, TimeUnit.SECONDS).build();
    private final CompareFactory compareFactory;
    private final HttpScriptExecutor scriptExecutor;

    /**
     * 单次请求（无状态查询地址）或脚本直接返回 data 时，把节点输出暂存在这里，
     * 由触发后统一调度的首次 queryStatus 取走作为终态结果，保证仍走统一的断言与状态上报链路
     */
    private final Map<String, QueryResponseModel> stagedResults = new ConcurrentHashMap<>();

    /**
     * v2 Action 主请求响应中提取的上下文变量（如 taskId），供状态查询地址/请求体中的占位符解析使用
     */
    private final Map<String, Map<String, Object>> triggerContexts = new ConcurrentHashMap<>();

    public HttpTrigger(CompareFactory compareFactory, HttpScriptExecutor scriptExecutor) {
        this.compareFactory = compareFactory;
        this.scriptExecutor = scriptExecutor;
    }

    @Override
    public ExecuteType type() {
        return ExecuteType.HTTP;
    }

    @Override
    public void triggerRun(HttpContext context, TaskNode taskNode) throws IOException {
        String method = normalizeMethod(context.getMethod());
        String url = context.getUrl();
        String bodyType = StringUtils.defaultIfBlank(context.getBodyType(), DEFAULT_BODY_TYPE);
        Map<String, String> headers = sanitizeHeaders(context.getHeaders());
        Map<String, Object> body = new LinkedHashMap<>();
        if (Objects.nonNull(context.getBody())) {
            body.putAll(context.getBody());
        }
        String rawBody = context.getRawBody();

        if (StringUtils.isNotBlank(context.getScript())) {
            Map<String, Object> scriptContext = buildScriptContext(context, taskNode, method, url,
                    headers, body, bodyType);
            HttpScriptExecutor.ScriptOutcome outcome =
                    scriptExecutor.execute(context.getScript(), scriptContext);
            if (outcome.isDirect()) {
                log.info("http script return data directly recordId={}", taskNode.getRecordId());
                stageResult(taskNode.getRecordId(), outcome.getData(), context.getExtracts());
                return;
            }
            Map<String, Object> override = outcome.getRequest();
            if (Objects.nonNull(override)) {
                method = overrideMethod(override, method);
                url = overrideUrl(override, url);
                bodyType = overrideBodyType(override, bodyType);
                headers = overrideHeaders(override, headers);
                body = overrideBody(override, body);
                if (override.containsKey("body")) {
                    //脚本覆盖了请求体后，不再使用定义里的原始请求体文本
                    rawBody = null;
                }
            }
        }

        log.info("start run http executor recordId={} method={} url={}",
                taskNode.getRecordId(), method, url);
        if (StringUtils.isBlank(url)) {
            throw new ExecuteException("HTTP 请求地址不能为空");
        }

        Map<String, Object> requestBody = new LinkedHashMap<>(body);
        //历史行为：请求体会附带运行记录Id；v2 Action 明确声明 injectRecordId=false 不追加
        if (!Boolean.FALSE.equals(context.getInjectRecordId())) {
            requestBody.put(RECORD_ID, taskNode.getRecordId());
        }
        Request request = buildRequest(method, url, bodyType, headers, requestBody, rawBody);

        //不读 body 也必须关闭 response，否则连接不会还给连接池，每次触发都新开一条 TCP
        try (Response response = okHttpClient.newCall(request).execute()) {
            if (!response.isSuccessful()) {
                ResponseBody responseBody = response.body();
                throw new ExecuteException(Objects.isNull(responseBody) ? response.message()
                        : responseBody.string());
            }
            ResponseBody responseBody = response.body();
            String responseText = Objects.isNull(responseBody) ? "" : responseBody.string();
            Map<String, Object> responseMap = parseResponse(responseText);
            if (hasQueryUrl(taskNode.getRefreshContext())) {
                //配置了状态查询地址时由 queryStatus 轮询决定最终结果，先暂存主请求提取的上下文变量
                Map<String, Object> triggerContext = extractValues(responseMap, context.getExtracts(),
                        ResponseValueExtractor.SOURCE_TRIGGER);
                if (!triggerContext.isEmpty()) {
                    triggerContexts.put(taskNode.getRecordId(), triggerContext);
                }
                //同步交给 master 作为续查上下文，client 失联后由其它节点仅恢复查询
                taskNode.getRefreshContext().setTriggerContext(triggerContext);
            } else {
                stageResult(taskNode.getRecordId(), responseMap, context.getExtracts());
            }
        }
    }

    private Request buildRequest(String method, String url, String bodyType,
            Map<String, String> headers, Map<String, Object> body, String rawBody) {
        Request.Builder builder = new Request.Builder().url(url).headers(Headers.of(headers));
        //OkHttp 仅 POST/PUT/PATCH 必须带请求体，GET/HEAD/DELETE/OPTIONS 允许空 body
        if (requiresBody(method)) {
            builder.method(method, createBody(bodyType, body, rawBody, headers));
        } else {
            builder.method(method, null);
        }
        return builder.build();
    }

    private boolean requiresBody(String method) {
        return "POST".equals(method) || "PUT".equals(method) || "PATCH".equals(method);
    }

    public RequestBody createBody(String bodyType, Map<String, Object> param) {
        return createBody(bodyType, param, null, null);
    }

    private RequestBody createBody(String bodyType, Map<String, Object> param, String rawBody,
            Map<String, String> headers) {
        String normalizedType = StringUtils.defaultIfBlank(bodyType, DEFAULT_BODY_TYPE).trim()
                .toLowerCase(Locale.ROOT);
        if (BODY_TYPE_NONE.equals(normalizedType)) {
            return RequestBody.create(null, new byte[0]);
        }
        if (BODY_TYPE_RAW.equals(normalizedType)) {
            String content = Objects.nonNull(rawBody) ? rawBody
                    : (Objects.isNull(param) ? "" : ContractJson.write(param));
            return RequestBody.create(resolveMediaType(headers, TEXT_MEDIA_TYPE), content);
        }
        if ("form-data".equals(normalizedType)) {
            MultipartBody.Builder builder = new MultipartBody.Builder().setType(MultipartBody.FORM);
            if (Objects.nonNull(param)) {
                param.forEach((key, value) -> builder.addFormDataPart(key, stringValue(value)));
            }
            return builder.build();
        }
        if ("x-www-form-urlencoded".equals(normalizedType)) {
            FormBody.Builder builder = new FormBody.Builder();
            if (Objects.nonNull(param)) {
                param.forEach((key, value) -> builder.add(key, stringValue(value)));
            }
            return builder.build();
        }
        String json;
        if (Objects.nonNull(param) && !param.isEmpty()) {
            json = ContractJson.write(param);
        } else if (StringUtils.isNotBlank(rawBody)) {
            json = rawBody;
        } else {
            json = ContractJson.write(param == null ? new LinkedHashMap<>() : param);
        }
        return RequestBody.create(MEDIA_TYPE, json);
    }

    private MediaType resolveMediaType(Map<String, String> headers, MediaType fallback) {
        if (Objects.isNull(headers) || headers.isEmpty()) {
            return fallback;
        }
        for (Map.Entry<String, String> entry : headers.entrySet()) {
            if ("Content-Type".equalsIgnoreCase(entry.getKey())
                    && StringUtils.isNotBlank(entry.getValue())) {
                MediaType mediaType = MediaType.parse(entry.getValue());
                if (Objects.nonNull(mediaType)) {
                    return mediaType;
                }
            }
        }
        return fallback;
    }

    private String stringValue(Object value) {
        return Objects.isNull(value) ? "" : String.valueOf(value);
    }

    @Override
    public QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode) {
        String recordId = Objects.isNull(taskNode) ? null : taskNode.getRecordId();
        QueryResponseModel staged = Objects.isNull(recordId) ? null
                : stagedResults.remove(recordId);
        if (Objects.nonNull(staged)) {
            return staged;
        }
        if (Objects.isNull(refreshContext) || StringUtils.isBlank(refreshContext.getUrl())) {
            QueryResponseModel responseModel = new QueryResponseModel();
            responseModel.setStatus(ProcessStatus.FAIL.getType());
            responseModel.setData(new LinkedHashMap<>());
            responseModel.addMessage("未配置状态查询地址且节点没有返回结果");
            return responseModel;
        }
        Map<String, Object> triggerContext = getTriggerContext(recordId);
        //queryOnly 续查恢复后 client 本地无主请求上下文，回退使用 master 下发的续查上下文
        if (triggerContext.isEmpty() && Objects.nonNull(refreshContext.getTriggerContext())) {
            triggerContext = refreshContext.getTriggerContext();
        }
        try {
            String method = normalizeQueryMethod(refreshContext.getMethod());
            String bodyType = StringUtils.defaultIfBlank(refreshContext.getBodyType(), DEFAULT_BODY_TYPE);
            Map<String, String> headers = sanitizeHeaders(
                    resolveHeaders(refreshContext.getHeaders(), triggerContext));
            Map<String, Object> body = resolveBody(refreshContext.getBody(), triggerContext);
            String rawBody = PlaceholderResolver.resolve(refreshContext.getRawBody(), triggerContext);
            String url = PlaceholderResolver.resolve(refreshContext.getUrl(), triggerContext);
            Request request = buildRequest(method, url, bodyType, headers, body, rawBody);
            try (Response response = okHttpClient.newCall(request).execute()) {
                ResponseBody responseBody = response.body();
                String result = Objects.isNull(responseBody) ? "" : responseBody.string();
                Map<String, Object> resultMap = StringUtils.isBlank(result) ? new LinkedHashMap<>()
                        : ContractJson.readMap(result);
                if (Objects.isNull(resultMap)) {
                    resultMap = new LinkedHashMap<>();
                }
                QueryResponseModel queryResponseModel = new QueryResponseModel();
                queryResponseModel.setData(resultMap);
                if (isWaitingForReady(refreshContext, response, resultMap)) {
                    queryResponseModel.setStatus(ProcessStatus.RUNNING.getType());
                    queryResponseModel.addMessage("等待数据就绪：未获取到判定字段 "
                            + refreshContext.getLoopExpression().getCompareKey() + "，继续轮询");
                    return queryResponseModel;
                }
                CompareResult compareResult = handleCompare(resultMap, refreshContext.getLoopExpression());
                if (Objects.nonNull(compareResult) && compareResult.isCompareSuccess()) {
                    queryResponseModel.setStatus(ProcessStatus.RUNNING.getType());
                    return queryResponseModel;
                }
                queryResponseModel.setStatus(response.isSuccessful() ? ProcessStatus.SUCCESS.getType() :
                        ProcessStatus.FAIL.getType());
                setFinalContext(queryResponseModel, recordId, triggerContext, resultMap,
                        refreshContext.getExtracts());
                return queryResponseModel;
            }
        } catch (IOException e) {
            log.error("request http error", e);
        } catch (RuntimeException e) {
            log.error("parse http query response error", e);
            QueryResponseModel responseModel = new QueryResponseModel();
            responseModel.setStatus(ProcessStatus.FAIL.getType());
            responseModel.setData(new LinkedHashMap<>());
            responseModel.addMessage("状态查询结果解析失败: " + e.getMessage());
            setFinalContext(responseModel, recordId, triggerContext, null, refreshContext.getExtracts());
            return responseModel;
        }
        return null;
    }

    @Override
    public void onQueryFinished(TaskNode taskNode) {
        if (Objects.isNull(taskNode) || Objects.isNull(taskNode.getRecordId())) {
            return;
        }
        String recordId = taskNode.getRecordId();
        triggerContexts.remove(recordId);
        stagedResults.remove(recordId);
    }

    @Override
    public Map<String, Object> queryContext(TaskNode taskNode) {
        if (Objects.isNull(taskNode) || !hasQueryUrl(taskNode.getRefreshContext())) {
            return null;
        }
        Map<String, Object> triggerContext = getTriggerContext(taskNode.getRecordId());
        Map<String, Object> resumeContext = new LinkedHashMap<>();
        resumeContext.put(NodeContextKeys.TYPE, NodeContextKeys.TYPE_HTTP);
        resumeContext.put(NodeContextKeys.TRIGGER_CONTEXT, new LinkedHashMap<>(triggerContext));
        return resumeContext;
    }

    private Map<String, Object> getTriggerContext(String recordId) {
        if (Objects.isNull(recordId)) {
            return Collections.emptyMap();
        }
        Map<String, Object> context = triggerContexts.get(recordId);
        return Objects.isNull(context) ? Collections.emptyMap() : context;
    }

    private Map<String, String> resolveHeaders(Map<String, String> headers,
            Map<String, Object> variables) {
        if (Objects.isNull(headers) || headers.isEmpty() || variables.isEmpty()) {
            return headers;
        }
        Map<String, String> resolved = new LinkedHashMap<>();
        headers.forEach((name, value) -> resolved.put(name,
                PlaceholderResolver.resolve(value, variables)));
        return resolved;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> resolveBody(Map<String, Object> body,
            Map<String, Object> variables) {
        if (Objects.isNull(body)) {
            return new LinkedHashMap<>();
        }
        if (variables.isEmpty()) {
            return new LinkedHashMap<>(body);
        }
        Object resolved = PlaceholderResolver.resolveObject(body, variables);
        if (resolved instanceof Map) {
            return (Map<String, Object>) resolved;
        }
        return new LinkedHashMap<>(body);
    }

    private void setFinalContext(QueryResponseModel responseModel, String recordId,
            Map<String, Object> triggerContext, Map<String, Object> pollResponse,
            List<ActionDefinition.ExtractDef> pollExtracts) {
        Map<String, Object> context = new LinkedHashMap<>(triggerContext);
        if (Objects.nonNull(pollExtracts) && !pollExtracts.isEmpty()) {
            context.putAll(ResponseValueExtractor.extractAll(pollResponse, pollExtracts,
                    ResponseValueExtractor.SOURCE_POLL));
        }
        if (Objects.nonNull(recordId)) {
            triggerContexts.remove(recordId);
        }
        if (!context.isEmpty()) {
            responseModel.setContext(context);
        }
    }

    private Map<String, Object> extractValues(Map<String, Object> response,
            List<ActionDefinition.ExtractDef> extracts, String source) {
        if (Objects.isNull(extracts) || extracts.isEmpty()) {
            return new LinkedHashMap<>();
        }
        return ResponseValueExtractor.extractAll(response, extracts, source);
    }

    private CompareResult handleCompare(Map<String, Object> response, CompareParameter compareInfo) {
        if (Objects.isNull(compareInfo)) {
            return null;
        }

        if (Objects.isNull(response)) {
            CompareResult compareResult = new CompareResult();
            compareResult.setCompareSuccess(false);
            compareResult.setErrorMessage("response is null");
            return compareResult;
        }
        CompareOperator compareOperator = compareFactory.getOperator(compareInfo.getOperator(),
                compareInfo.getValueType());
        if (Objects.isNull(compareOperator)) {
            CompareResult compareResult = new CompareResult();
            compareResult.setCompareSuccess(false);
            compareResult.setErrorMessage("not support operator [" + compareInfo.getOperator() + "]");
            return compareResult;
        }
        CompareDefine compareDefine = new CompareDefine();
        compareDefine.setResponseValue(extractCompareValue(response, compareInfo));
        compareDefine.setExpectValue(compareInfo.getValue());
        return compareOperator.compare(compareDefine);
    }

    /**
     * 开启「等待数据就绪」且状态查询返回 2xx 时，判定字段取不到值视为记录尚未就绪，继续轮询；
     * 取到值后仍按持续轮询条件正常判定，非 2xx 仍结束轮询
     */
    private boolean isWaitingForReady(RefreshContext refreshContext, Response response,
            Map<String, Object> responseMap) {
        if (!Boolean.TRUE.equals(refreshContext.getLoopWaitReady()) || !response.isSuccessful()) {
            return false;
        }
        CompareParameter loopExpression = refreshContext.getLoopExpression();
        if (Objects.isNull(loopExpression)) {
            return false;
        }
        return Objects.isNull(extractCompareValue(responseMap, loopExpression));
    }

    private Object extractCompareValue(Map<String, Object> response, CompareParameter compareInfo) {
        Object responseValue = ResponseValueExtractor.extract(response, compareInfo.getCompareKey());
        if (Objects.isNull(responseValue) && response.containsKey(compareInfo.getCompareKey())) {
            responseValue = response.get(compareInfo.getCompareKey());
        }
        return responseValue;
    }

    private Map<String, Object> buildScriptContext(HttpContext context, TaskNode taskNode,
            String method, String url, Map<String, String> headers, Map<String, Object> body,
            String bodyType) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("method", method);
        request.put("url", url);
        request.put("headers", headers);
        request.put("body", body);
        request.put("bodyType", bodyType);

        Map<String, Object> runtime = new LinkedHashMap<>();
        runtime.put("recordId", taskNode.getRecordId());
        runtime.put("historyId", taskNode.getHistoryId());
        runtime.put("nodeId", taskNode.getNodeId());
        runtime.put("stageId", taskNode.getStageId());
        runtime.put("branch", taskNode.getBranch());
        runtime.put("pipelineId", context.getPipelineId());

        Map<String, Object> ctx = new LinkedHashMap<>();
        ctx.put("params", Optional.ofNullable(context.getParams()).orElseGet(LinkedHashMap::new));
        ctx.put("request", request);
        ctx.put("context", runtime);
        return ctx;
    }

    private String overrideMethod(Map<String, Object> request, String current) {
        Object value = request.get("method");
        return Objects.isNull(value) ? current : normalizeMethod(String.valueOf(value));
    }

    private String overrideUrl(Map<String, Object> request, String current) {
        Object value = request.get("url");
        return Objects.isNull(value) ? current : String.valueOf(value).trim();
    }

    private String overrideBodyType(Map<String, Object> request, String current) {
        Object value = request.get("bodyType");
        return Objects.isNull(value) ? current : StringUtils.defaultIfBlank(String.valueOf(value), current);
    }

    private Map<String, String> overrideHeaders(Map<String, Object> request, Map<String, String> current) {
        if (!request.containsKey("headers")) {
            return current;
        }
        Object value = request.get("headers");
        if (Objects.isNull(value)) {
            return new LinkedHashMap<>();
        }
        if (!(value instanceof Map)) {
            throw new ExecuteException("脚本返回的 request.headers 必须是对象");
        }
        Map<String, String> headers = new LinkedHashMap<>();
        ((Map<?, ?>) value).forEach((key, val) -> {
            if (Objects.isNull(key) || StringUtils.isBlank(String.valueOf(key)) || Objects.isNull(val)) {
                return;
            }
            headers.put(String.valueOf(key), String.valueOf(val));
        });
        return headers;
    }

    private Map<String, Object> overrideBody(Map<String, Object> request, Map<String, Object> current) {
        if (!request.containsKey("body")) {
            return current;
        }
        Object value = request.get("body");
        if (Objects.isNull(value)) {
            return new LinkedHashMap<>();
        }
        if (value instanceof Map) {
            Map<String, Object> body = new LinkedHashMap<>();
            ((Map<?, ?>) value).forEach((key, val) -> body.put(String.valueOf(key), val));
            return body;
        }
        if (value instanceof String) {
            String text = (String) value;
            if (StringUtils.isBlank(text)) {
                return new LinkedHashMap<>();
            }
            try {
                Map<String, Object> parsed = ContractJson.readMap(text);
                return Objects.isNull(parsed) ? new LinkedHashMap<>() : parsed;
            } catch (RuntimeException e) {
                throw new ExecuteException("脚本返回的 request.body 不是合法 JSON 对象");
            }
        }
        throw new ExecuteException("脚本返回的 request.body 必须是对象");
    }

    private void stageResult(String recordId, Map<String, Object> data,
            List<ActionDefinition.ExtractDef> extracts) {
        Map<String, Object> resultData = Objects.isNull(data) ? new LinkedHashMap<>() : data;
        QueryResponseModel responseModel = new QueryResponseModel();
        responseModel.setStatus(ProcessStatus.SUCCESS.getType());
        responseModel.setData(resultData);
        Map<String, Object> context = extractValues(resultData, extracts,
                ResponseValueExtractor.SOURCE_TRIGGER);
        if (!context.isEmpty()) {
            responseModel.setContext(context);
        }
        stagedResults.put(recordId, responseModel);
    }

    private Map<String, Object> parseResponse(String responseText) {
        if (StringUtils.isBlank(responseText)) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> resultMap = ContractJson.readMap(responseText);
            return Objects.isNull(resultMap) ? new LinkedHashMap<>() : resultMap;
        } catch (RuntimeException e) {
            log.info("http response is not json object, keep raw content");
            Map<String, Object> rawMap = new LinkedHashMap<>();
            rawMap.put("raw", responseText);
            return rawMap;
        }
    }

    private boolean hasQueryUrl(RefreshContext refreshContext) {
        return Objects.nonNull(refreshContext) && StringUtils.isNotBlank(refreshContext.getUrl());
    }

    private String normalizeMethod(String method) {
        return StringUtils.isBlank(method) ? DEFAULT_METHOD : method.trim().toUpperCase(Locale.ROOT);
    }

    private String normalizeQueryMethod(String method) {
        return StringUtils.isBlank(method) ? DEFAULT_QUERY_METHOD : method.trim().toUpperCase(Locale.ROOT);
    }

    private Map<String, String> sanitizeHeaders(Map<String, String> headers) {
        Map<String, String> result = new LinkedHashMap<>();
        if (Objects.isNull(headers)) {
            return result;
        }
        headers.forEach((name, value) -> {
            if (StringUtils.isNotBlank(name) && Objects.nonNull(value)) {
                result.put(name, value);
            }
        });
        return result;
    }
}
