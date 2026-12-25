package com.zj.client.handler.feature.executor.invoker.strategy;

import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.client.handler.feature.executor.compare.CompareHandler;
import com.zj.client.handler.feature.executor.interceptor.InterceptorProxy;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.TemplateType;
import com.zj.contract.model.feature.ExecutePointDto;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.support.exception.ExecuteException;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/1/17
 */
@Slf4j
@Component
public class ForExecuteStrategy extends BaseExecuteStrategy{

  public ForExecuteStrategy(InterceptorProxy interceptorProxy,
      List<IExecuteInvoker> executeInvokers,
      CompareHandler compareHandler) {
    super(interceptorProxy, executeInvokers, compareHandler);
  }

  @Override
  public List<TemplateType> getType() {
    return Collections.singletonList(TemplateType.FOR);
  }

  @Override
  public List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext) {
    log.info("start execute ForExecuteStrategy");
    ExecutorUnit executorUnit = executePoint.getExecutorUnit();
    List<ExecutePointDto> executePoints = executorUnit.getExecutePoints();
    if (CollectionUtils.isEmpty(executePoints)) {
      throw new ExecuteException("for loop body execute points is empty, check the loop configuration");
    }
    int size = parseLoopSize(executorUnit.getMethod());
    List<FeatureResponse> responses = new ArrayList<>();
    for (int i = 0; i < size; i++) {
      featureExecuteContext.set("$index", i);
      List<FeatureResponse> responseList = executePoints.stream().map(executePointDto -> {
        ExecutePointVo point = toExecutePoint(executePointDto);
        return executeFeature(featureExecuteContext, point);
      }).collect(Collectors.toList());

      featureExecuteContext.remove("$index");
      responses.addAll(responseList);
    }
    return responses;
  }

  private int parseLoopSize(String method) {
    if (StringUtils.isBlank(method)) {
      log.warn("for loop count is empty, fallback to 1");
      return 1;
    }
    int size;
    try {
      size = Integer.parseInt(method.trim());
    } catch (NumberFormatException e) {
      log.warn("for loop count is invalid: {}, fallback to 1", method);
      return 1;
    }
    if (size <= 0) {
      log.warn("for loop count is not positive: {}, fallback to 1", method);
      return 1;
    }
    return size;
  }
}
