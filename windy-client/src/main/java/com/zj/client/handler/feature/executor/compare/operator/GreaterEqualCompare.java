package com.zj.client.handler.feature.executor.compare.operator;

import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.CompareResult;
import com.zj.common.enums.CompareType;
import org.springframework.stereotype.Component;

import java.util.Objects;

@Component
public class GreaterEqualCompare extends BaseCompare {

  @Override
  public CompareType getType() {
    return CompareType.GREATER_EQUAL;
  }

  @Override
  public CompareResult compare(CompareDefine compareDefine) {
    Double responseValue = parseNumber(compareDefine.getResponseValue());
    if (Objects.isNull(responseValue)) {
      return createFailResult("response value is null");
    }
    Double expectValue = parseNumber(compareDefine.getExpectValue());
    if (Objects.isNull(expectValue)) {
      return createFailResult("expect value is not a number");
    }
    CompareResult compareResult = createSuccessResult();
    if (responseValue < expectValue) {
      compareResult.setErrorType(ErrorCode.COMPARE_ERROR);
      compareResult.setErrorMessage("response value < expect value");
    }
    return compareResult;
  }
}
