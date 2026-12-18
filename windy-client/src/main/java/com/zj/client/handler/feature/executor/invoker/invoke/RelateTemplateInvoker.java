package com.zj.client.handler.feature.executor.invoker.invoke;

import com.alibaba.fastjson.JSON;
import com.zj.client.handler.feature.executor.interceptor.VariableInterceptor;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.InvokerType;
import com.zj.common.enums.Position;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.plugin.loader.ParameterDefine;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Component
public class RelateTemplateInvoker implements IExecuteInvoker {
    private final MethodInvoke methodInvoke;
    private final VariableInterceptor variableInterceptor;

    public RelateTemplateInvoker(MethodInvoke methodInvoke, VariableInterceptor variableInterceptor) {
        this.methodInvoke = methodInvoke;
        this.variableInterceptor = variableInterceptor;
    }

    @Override
    public InvokerType type() {
        return InvokerType.RELATED_TEMPLATE;
    }

    @Override
    public Object invoke(ExecutorUnit executorUnit, FeatureExecuteContext featureExecuteContext) {
        List<ParameterDefine> params = Optional.ofNullable(executorUnit.getParams())
                .orElse(Collections.emptyList());
        log.info("origin executorUnit name={} service={} paramSize={}", executorUnit.getName(),
            executorUnit.getService(), params.size());
        Map<String, Object> bodyMap = new HashMap<>();
        params.stream().filter(parameterDefine -> Objects.equals(parameterDefine.getPosition(),
                Position.Body.name())).forEach(param -> bodyMap.put(param.getParamKey(),
                MethodInvoke.convertDataToType(param)));
        String body = Optional.of(bodyMap).filter(map -> !map.isEmpty()).map(JSON::toJSONString).orElse("");

        ExecutorUnit relatedTemplateUnit = executorUnit.getRelatedTemplate();
        List<ParameterDefine> relatedParams = Optional.ofNullable(relatedTemplateUnit.getParams())
                .orElse(Collections.emptyList());
        relatedParams.forEach(param ->{
            if (Objects.equals(param.getParamKey(), "url")) {
                log.info("get request url = {}", executorUnit.getService());
                param.setValue(executorUnit.getService());
            }
            if (Objects.equals(param.getParamKey(), "body")) {
                param.setValue(body);
            }
            if (Objects.equals(param.getParamKey(), "headers")) {
                param.setValue(executorUnit.getHeaders());
            }
            if (Objects.equals(param.getParamKey(), "method")) {
                param.setValue(executorUnit.getMethod());
            }
        });
        variableInterceptor.filterVariable(relatedTemplateUnit, featureExecuteContext);
        return methodInvoke.invoke(relatedTemplateUnit, featureExecuteContext);
    }
}
