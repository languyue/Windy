package com.zj.client.handler.feature.executor.invoker.strategy;

import com.alibaba.fastjson.JSON;
import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.client.handler.feature.executor.vo.ScriptConfig;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.client.handler.feature.executor.compare.CompareHandler;
import com.zj.client.handler.feature.executor.interceptor.InterceptorProxy;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.TemplateType;
import com.zj.contract.support.exception.ExecuteException;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.plugin.loader.ExecuteDetailVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import javax.script.Bindings;
import javax.script.ScriptEngine;
import javax.script.ScriptEngineManager;
import javax.script.ScriptException;
import javax.script.SimpleBindings;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Slf4j
@Component
public class ScriptExecuteStrategy extends BaseExecuteStrategy {

    /**
     * Nashorn 的 ScriptEngine 不是线程安全的，多个用例线程共用一个实例会互相污染 Global 作用域，
     * 所以每个线程持有自己的实例（线程由 external-io 池复用，实例随之复用）
     */
    private final ThreadLocal<ScriptEngine> engineHolder =
            ThreadLocal.withInitial(() -> new ScriptEngineManager().getEngineByName("JavaScript"));

    protected ScriptExecuteStrategy(InterceptorProxy interceptorProxy, List<IExecuteInvoker> executeInvokers,
                                    CompareHandler compareHandler) {
        super(interceptorProxy, executeInvokers, compareHandler);
    }

    @Override
    public List<TemplateType> getType() {
        return Collections.singletonList(TemplateType.SCRIPT);
    }

    @Override
    public List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext) {
        log.info("start handle script recordId={} contextSize={}", featureExecuteContext.getRecordId(),
                featureExecuteContext.toMap().size());
        FeatureResponse response;
        ExecutorUnit executorUnit = executePoint.getExecutorUnit();
        long startTime = System.currentTimeMillis();
        try {
            // 执行 JavaScript 代码
            String script = executorUnit.getService();
            Object result = executeJavaScript(featureExecuteContext, script);

            //脚本执行结果添加到当前用例的上下文中
            Map<String, Object> resultMap = (Map<String, Object>) result;
            log.info("handle script resultSize={}", Objects.isNull(resultMap) ? 0 : resultMap.size());
            featureExecuteContext.bindMap(resultMap);
            ExecuteDetailVo executeDetail = new ExecuteDetailVo();
            //脚本返回值本身就是对象，直接作为响应体交给断言比较，不再转成 JSON 字符串
            executeDetail.setResBody(result);
            executeDetail.setStatus(true);
            response = FeatureResponse.builder().name(executorUnit.getName()).pointId(executePoint.getPointId())
                    .executeDetailVo(executeDetail).startTime(startTime).build();
            response.setStatus(response.getExecuteStatus());

            //如果配置了全局覆盖则将返回变量添加context中
            ScriptConfig scriptConfig = JSON.parseObject(executorUnit.getMethod(), ScriptConfig.class);
            log.info("log script config global={}",
                    Objects.isNull(scriptConfig) ? null : scriptConfig.getGlobal());
            if (Objects.nonNull(scriptConfig) && scriptConfig.getGlobal()) {
                log.info("script config cover global , then add result to response");
                response.setContext(resultMap);
            }
        } catch (Exception e) {
            log.info("execute javascript error", e);
            ExecuteDetailVo executeDetail = new ExecuteDetailVo();
            executeDetail.setErrorMessage(e.toString());
            executeDetail.setStatus(false);
            response = FeatureResponse.builder().name(executorUnit.getName()).pointId(executePoint.getPointId())
                    .executeDetailVo(executeDetail).startTime(startTime).build();
            response.setStatus(response.getExecuteStatus());
        }
        return Collections.singletonList(response);
    }

    private Object executeJavaScript(FeatureExecuteContext featureExecuteContext, String script) throws ScriptException {
        if (StringUtils.isBlank(script)) {
            log.info("execute script is empty, not execute");
            throw new ExecuteException("execute script is empty, not execute");
        }

        Bindings bindings = new SimpleBindings();
        Map<String, Object> context = featureExecuteContext.toMap();
        bindings.put("context", context);
        String execScript = "function execute(context) {" + script + "}execute(context);";
        ScriptEngine engine = engineHolder.get();
        if (Objects.isNull(engine)) {
            log.info("javascript engine not available");
            throw new ExecuteException("javascript engine not available");
        }
        Object result = engine.eval(execScript, bindings);
        if (!(result instanceof Map)) {
            log.info("after execute script , can not get map result");
            throw new ExecuteException("after execute script , can not get map result");
        }
        return result;
    }
}
