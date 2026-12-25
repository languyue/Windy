package com.zj.client.handler.feature.executor.compare;

import com.zj.client.handler.feature.executor.compare.ognl.OgnlDataParser;
import com.zj.client.handler.feature.executor.compare.operator.CompareFactory;
import com.zj.common.entity.WindyConstants;
import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.CompareResult;
import com.zj.common.enums.CompareType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.ContractJson;
import com.zj.plugin.loader.ExecuteDetailVo;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.CollectionUtils;

import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

@Slf4j
@Component
public class CompareHandler {
    public static final String TIP_FORMAT = "compare key[%s] expect value is[%s] but find [%s]";
    private final OgnlDataParser ognlDataParser = new OgnlDataParser();

    private final CompareFactory compareFactory;

    public CompareHandler(CompareFactory compareFactory) {
        this.compareFactory = compareFactory;
    }

    public CompareResult compare(ExecuteDetailVo executeDetailVo, List<CompareDefine> compareDefines) {
        CompareResult compareResult = new CompareResult();
        compareResult.setCompareSuccess(true);
        if (CollectionUtils.isEmpty(compareDefines)) {
            log.warn("compare defines is empty");
            return compareResult;
        }

        //过滤比较Key不能为空
        compareDefines = compareDefines.stream().filter(Objects::nonNull)
                .filter(compare -> StringUtils.isNoneBlank(compare.getCompareKey()))
                .collect(Collectors.toList());

        preHandle(executeDetailVo, compareDefines);
        log.info("step 4 execute compare pre Handle");

        for (CompareDefine compareDefine : compareDefines) {
            compareResult = compareOne(compareDefine);
            if (!compareResult.isCompareSuccess()) {
                compareResult.setDescription(String.format(TIP_FORMAT, compareDefine.getCompareKey(),
                        compareDefine.getExpectValue(), compareDefine.getResponseValue()));
                compareResult.setErrorType(ErrorCode.COMPARE_ERROR);
                return compareResult;
            }
        }
        return compareResult;
    }

    private CompareResult compareOne(CompareDefine compareDefine) {
        try {
            CompareResult compareResult = new CompareResult();
            CompareOperator compareOperator = compareFactory.getOperator(compareDefine.getOperator());
            if (Objects.isNull(compareOperator)) {
                compareResult.setCompareSuccess(false);
                compareResult.setErrorMessage("not support operator [" + compareDefine.getOperator() + "]");
                return compareResult;
            }
            log.info("step 5 compare Operator ={} execute", compareOperator.getType().getOperator());

            compareResult = compareOperator.compare(compareDefine);
            return compareResult;
        } catch (Exception e) {
            log.info("compare result error, response={} expect={}",
                    ContractJson.write(compareDefine.getResponseValue()), compareDefine.getExpectValue());
            throw e;
        }
    }

    /**
     * 预处理是将全局符替换成运行后的真实数据
     */
    private void preHandle(ExecuteDetailVo executeDetailVo, List<CompareDefine> compareDefines) {
        if (Objects.isNull(executeDetailVo.responseBody())) {
            return;
        }

        compareDefines.stream().filter(CompareHandler::isNeedWrapResponseData).forEach(compareDefine ->
                exchangeOneCompareData(executeDetailVo, compareDefine));
    }

    public void exchangeOneCompareData(ExecuteDetailVo executeDetailVo, CompareDefine compareDefine) {
        String key = compareDefine.getCompareKey();
        if (Objects.equals(key, WindyConstants.RESPONSE_CODE)) {
            compareDefine.setResponseValue(String.valueOf(executeDetailVo.responseStatus()));
            return;
        }

        if (Objects.equals(key, WindyConstants.RESPONSE_BODY)) {
            compareDefine.setResponseValue(executeDetailVo.responseBody());
            return;
        }

        Object result = ognlDataParser.exchangeOgnlResponseValue(executeDetailVo.responseBody(), key);
        compareDefine.setResponseValue(result);
    }

    private static boolean isNeedWrapResponseData(CompareDefine compare) {
        //CompareType.NOT_EMPTY 操作符不需要expectValue
        if (StringUtils.isNoneBlank(compare.getCompareKey()) && Objects.equals(CompareType.NOT_EMPTY.getOperator(),
                compare.getOperator())) {
            return true;
        }
        return StringUtils.isNoneBlank(compare.getCompareKey()) && StringUtils.isNoneBlank(compare.getExpectValue());
    }
}
