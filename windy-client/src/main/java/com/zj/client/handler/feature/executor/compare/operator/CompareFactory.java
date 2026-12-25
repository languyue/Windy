package com.zj.client.handler.feature.executor.compare.operator;

import com.zj.client.handler.feature.executor.compare.CompareOperator;
import com.zj.common.enums.CompareType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

/**
 * @author guyuelan
 * @since 2023/6/14
 */
@Component
public class CompareFactory {

  /**
   * 新编排（pipeline-schema.js）统一使用 eq/ne/gt/gte/lt/lte，这里映射回 CompareType 的操作符。
   * eq/== 需要按 valueType 区分数字比较和字符串比较，在 getOperator 中单独处理
   */
  private static final Map<String, String> OPERATOR_ALIAS = new HashMap<>();

  static {
    OPERATOR_ALIAS.put("ne", CompareType.NOT_SAME.getOperator());
    OPERATOR_ALIAS.put("!=", CompareType.NOT_SAME.getOperator());
    OPERATOR_ALIAS.put("<>", CompareType.NOT_SAME.getOperator());
    OPERATOR_ALIAS.put("gt", CompareType.GREATER.getOperator());
    OPERATOR_ALIAS.put("gte", CompareType.GREATER_EQUAL.getOperator());
    OPERATOR_ALIAS.put("lt", CompareType.LESS.getOperator());
    OPERATOR_ALIAS.put("lte", CompareType.LESS_EQUAL.getOperator());
  }

  private final Map<String, CompareOperator> compareOperators;

  public CompareFactory(List<CompareOperator> operators) {
    this.compareOperators = operators.stream().collect(Collectors.toMap(
        compareOperator -> compareOperator.getType().getOperator(),
        compareOperator -> compareOperator));
  }

  public CompareOperator getOperator(String operator) {
    return getOperator(operator, null);
  }

  /**
   * 兼容新编排操作符：数字类型的 eq 用数字比较 "="，文本/布尔用字符串比较 equal，
   * 避免非数字断言被当数字解析而误判
   */
  public CompareOperator getOperator(String operator, String valueType) {
    if (StringUtils.isBlank(operator)) {
      return null;
    }
    CompareOperator compareOperator = compareOperators.get(operator);
    if (Objects.nonNull(compareOperator)) {
      return compareOperator;
    }
    String normalized = operator.trim().toLowerCase();
    if (Objects.equals("eq", normalized) || Objects.equals("==", normalized)) {
      return compareOperators.get(isNumericType(valueType) ? CompareType.EQUAL.getOperator()
          : CompareType.SAME.getOperator());
    }
    String alias = OPERATOR_ALIAS.get(normalized);
    return Objects.isNull(alias) ? null : compareOperators.get(alias);
  }

  private boolean isNumericType(String valueType) {
    String type = StringUtils.trimToEmpty(valueType).toLowerCase();
    return Objects.equals("integer", type) || Objects.equals("int", type)
        || Objects.equals("long", type) || Objects.equals("number", type)
        || Objects.equals("float", type) || Objects.equals("double", type);
  }
}
