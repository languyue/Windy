package com.zj.client.handler.feature.executor.invoker.strategy;

import com.zj.client.handler.feature.executor.compare.CompareHandler;
import com.zj.client.handler.feature.executor.interceptor.InterceptorProxy;
import com.zj.client.handler.feature.executor.invoker.IExecuteInvoker;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.InvokerType;
import com.zj.common.enums.TemplateType;
import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.plugin.loader.ExecuteDetailVo;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 组件执行耗时与开始时间记录回归。
 *
 * @author guyuelan
 */
public class BaseExecuteStrategyTest {

  @Test
  public void executeFeatureShouldRecordStartTimeAndSpendTime() {
    IExecuteInvoker invoker = new IExecuteInvoker() {
      @Override
      public InvokerType type() {
        return InvokerType.METHOD;
      }

      @Override
      public Object invoke(ExecutorUnit executorUnit, FeatureExecuteContext featureExecuteContext) {
        try {
          Thread.sleep(20);
        } catch (InterruptedException e) {
          Thread.currentThread().interrupt();
        }
        ExecuteDetailVo executeDetailVo = new ExecuteDetailVo();
        executeDetailVo.setStatus(true);
        return executeDetailVo;
      }
    };
    TestExecuteStrategy strategy = new TestExecuteStrategy(new InterceptorProxy(Collections.emptyList()),
        Collections.singletonList(invoker), new CompareHandler(null));

    ExecutePointVo executePoint = new ExecutePointVo();
    executePoint.setPointId("point-1");
    ExecutorUnit executorUnit = new ExecutorUnit();
    executorUnit.setName("mock-component");
    executorUnit.setInvokeType(InvokerType.METHOD.getType());
    executePoint.setExecutorUnit(executorUnit);

    long before = System.currentTimeMillis();
    FeatureResponse response = strategy.executeFeature(new FeatureExecuteContext(), executePoint);
    long after = System.currentTimeMillis();

    assertNotNull(response.getStartTime());
    assertTrue(response.getStartTime() >= before && response.getStartTime() <= after,
        "开始时间应落在本次执行区间内");
    assertNotNull(response.getSpendTime());
    assertTrue(response.getSpendTime() >= 10, "耗时应包含组件执行时间");
    assertTrue(response.getStartTime() + response.getSpendTime() <= after);
  }

  private static class TestExecuteStrategy extends BaseExecuteStrategy {

    protected TestExecuteStrategy(InterceptorProxy interceptorProxy, List<IExecuteInvoker> executeInvokers,
                                  CompareHandler compareHandler) {
      super(interceptorProxy, executeInvokers, compareHandler);
    }

    @Override
    public List<TemplateType> getType() {
      return Collections.singletonList(TemplateType.NORMAL);
    }

    @Override
    public List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext) {
      return Collections.singletonList(executeFeature(featureExecuteContext, executePoint));
    }
  }
}
