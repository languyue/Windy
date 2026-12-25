package com.zj.client.handler.feature.executor.compare.operator;

import com.zj.client.handler.feature.executor.compare.CompareOperator;
import com.zj.contract.model.feature.CompareResult;
import com.zj.contract.support.exception.ErrorCode;

import java.util.Objects;

public abstract class BaseCompare implements CompareOperator {

    public CompareResult createSuccessResult(){
        CompareResult result = new CompareResult();
        result.setCompareSuccess(true);
        result.setErrorMessage(ErrorCode.SUCCESS.getMessage());
        return result;
    }

    public CompareResult createFailResult(String errorMessage){
        CompareResult result = new CompareResult();
        result.setCompareSuccess(false);
        result.setErrorMessage(errorMessage);
        return result;
    }

    /**
     * 响应值可能缺失（字段不存在）或不是数字，解析失败返回 null 由比较器按断言失败处理，
     * 避免 NumberFormatException 逃逸到节点轮询层被统一吞成 loop query status error
     */
    protected Double parseNumber(Object value) {
        if (Objects.isNull(value)) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty() || "null".equalsIgnoreCase(text)) {
            return null;
        }
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
