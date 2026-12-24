package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.zj.contract.support.exception.ExecuteException;
import com.zj.contract.support.json.ContractJson;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.script.Bindings;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.script.ScriptException;
import javax.script.SimpleBindings;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * HTTP 节点脚本执行器。
 *
 * <p>脚本以函数体方式执行，入参为 ctx = { params, request, context }。
 * ctx 与返回值通过 JSON 字符串在 Nashorn 与 Java 之间传递，避免 Java Map 在脚本内的互操作差异。</p>
 *
 * <p>返回值约定：
 * <ul>
 *   <li>不返回 / 返回 null / 返回 ctx：使用（脚本修改后的）ctx.request 发起请求；</li>
 *   <li>返回 { request: {...} }：使用指定请求发起请求；</li>
 *   <li>返回 { data: {...} } 或普通对象：不发起 HTTP，直接作为节点输出。</li>
 * </ul>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class HttpScriptExecutor {

    private static final String ENGINE_NAME = "JavaScript";

    /**
     * Nashorn ScriptEngine 非线程安全，每个执行线程持有独立实例
     */
    private final ThreadLocal<ScriptEngine> engineHolder =
            ThreadLocal.withInitial(() -> new ScriptEngineManager().getEngineByName(ENGINE_NAME));

    public ScriptOutcome execute(String script, Map<String, Object> context) {
        if (StringUtils.isBlank(script)) {
            return ScriptOutcome.request(null);
        }
        ScriptEngine engine = engineHolder.get();
        if (Objects.isNull(engine)) {
            throw new ExecuteException("javascript engine not available");
        }
        String ctxJson = ContractJson.write(context);
        Bindings bindings = new SimpleBindings();
        bindings.put("__ctxJson", ctxJson);
        String wrapped = "var __ctx = JSON.parse(__ctxJson);"
                + "var __result = (function(ctx) {" + script + "\n})(__ctx);"
                + "JSON.stringify({ result: (__result === undefined ? null : __result), request: __ctx.request });";
        try {
            Object output = engine.eval(wrapped, bindings);
            return parseOutput(Objects.isNull(output) ? null : String.valueOf(output));
        } catch (ScriptException e) {
            log.warn("execute http node script error", e);
            throw new ExecuteException("脚本执行失败: " + e.getMessage());
        }
    }

    private ScriptOutcome parseOutput(String output) {
        if (StringUtils.isBlank(output)) {
            throw new ExecuteException("脚本返回值无法解析");
        }
        Map<String, Object> envelope = ContractJson.readMap(output);
        if (Objects.isNull(envelope)) {
            throw new ExecuteException("脚本返回值无法解析");
        }
        Object result = envelope.get("result");
        if (Objects.isNull(result)) {
            return ScriptOutcome.request(asObjectMap(envelope.get("request"), "脚本上下文 request "));
        }
        Map<String, Object> resultMap = asObjectMap(result, "脚本返回值");
        if (Objects.isNull(resultMap)) {
            return ScriptOutcome.request(asObjectMap(envelope.get("request"), "脚本上下文 request "));
        }
        if (resultMap.containsKey("request") && Objects.nonNull(resultMap.get("request"))) {
            return ScriptOutcome.request(asObjectMap(resultMap.get("request"), "脚本返回的 request "));
        }
        if (resultMap.containsKey("data")) {
            Map<String, Object> data = asObjectMap(resultMap.get("data"), "脚本返回的 data ");
            if (Objects.isNull(data)) {
                throw new ExecuteException("脚本返回的 data 必须是 JSON 对象");
            }
            return ScriptOutcome.direct(data);
        }
        return ScriptOutcome.direct(resultMap);
    }

    private Map<String, Object> asObjectMap(Object value, String label) {
        if (Objects.isNull(value)) {
            return null;
        }
        if (!(value instanceof Map)) {
            throw new ExecuteException(label + "必须是 JSON 对象");
        }
        Map<String, Object> result = new LinkedHashMap<>();
        ((Map<?, ?>) value).forEach((key, val) -> result.put(String.valueOf(key), val));
        return result;
    }

    @Getter
    public static class ScriptOutcome {
        private final boolean direct;
        private final Map<String, Object> data;
        private final Map<String, Object> request;

        private ScriptOutcome(boolean direct, Map<String, Object> data, Map<String, Object> request) {
            this.direct = direct;
            this.data = data;
            this.request = request;
        }

        public static ScriptOutcome direct(Map<String, Object> data) {
            return new ScriptOutcome(true, data, null);
        }

        public static ScriptOutcome request(Map<String, Object> request) {
            return new ScriptOutcome(false, null, request);
        }
    }
}
