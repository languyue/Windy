package com.zj.client.handler.feature.executor.compare.operator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.CompareResult;
import org.junit.jupiter.api.Test;

public class NumericCompareTest {

  @Test
  void greaterEqualShouldFailWhenResponseValueMissing() {
    CompareResult result = new GreaterEqualCompare().compare(define(null, "90"));
    assertFalse(result.isCompareSuccess());
    assertEquals("response value is null", result.getErrorMessage());
  }

  @Test
  void greaterEqualShouldFailWhenResponseValueNotNumber() {
    CompareResult result = new GreaterEqualCompare().compare(define("abc", "90"));
    assertFalse(result.isCompareSuccess());
  }

  @Test
  void greaterEqualShouldCompareNumbers() {
    assertFalse(new GreaterEqualCompare().compare(define(0, "90")).isCompareSuccess());
    assertTrue(new GreaterEqualCompare().compare(define(100, "90")).isCompareSuccess());
    assertTrue(new GreaterEqualCompare().compare(define("95.5", "90")).isCompareSuccess());
  }

  @Test
  void otherNumericComparesShouldTolerateNullResponse() {
    assertFalse(new GreaterCompare().compare(define(null, "1")).isCompareSuccess());
    assertFalse(new LessCompare().compare(define(null, "1")).isCompareSuccess());
    assertFalse(new LessEqualCompare().compare(define(null, "1")).isCompareSuccess());
  }

  private CompareDefine define(Object response, String expect) {
    CompareDefine define = new CompareDefine();
    define.setResponseValue(response);
    define.setExpectValue(expect);
    return define;
  }
}
