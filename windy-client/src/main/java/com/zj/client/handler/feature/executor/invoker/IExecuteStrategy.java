package com.zj.client.handler.feature.executor.invoker;

import com.zj.contract.model.feature.exec.ExecutePointVo;
import com.zj.contract.model.feature.FeatureResponse;
import com.zj.client.handler.feature.executor.vo.FeatureExecuteContext;
import com.zj.common.enums.TemplateType;

import java.util.List;

/**
 * @author guyuelan
 * @since 2023/1/17
 */
public interface IExecuteStrategy {

  List<TemplateType> getType();

  List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext);

  /**
   * 执行执行点，支持异步执行点执行完成后回调最终状态
   */
  default List<FeatureResponse> execute(ExecutePointVo executePoint, FeatureExecuteContext featureExecuteContext,
      IAsyncExecuteListener asyncExecuteListener) {
    return execute(executePoint, featureExecuteContext);
  }
}
