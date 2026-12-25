package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * Action 连接测试：地址中漏写 $ 的单花括号占位符识别回归。
 *
 * @author guyuelan
 */
public class ActionTestServiceTest {

  @Test
  void findSingleBracePlaceholdersDetectsMissingDollar() {
    assertEquals("{recordId}", ActionTestService.findSingleBracePlaceholders(
        "${baseUrl}/v1/devops/feature/task/record/{recordId}"));
  }

  @Test
  void findSingleBracePlaceholdersIgnoresValidPlaceholder() {
    assertEquals("", ActionTestService.findSingleBracePlaceholders(
        "${baseUrl}/v1/devops/feature/task/record/${recordId}"));
  }

  @Test
  void findSingleBracePlaceholdersIgnoresPlainJson() {
    assertEquals("", ActionTestService.findSingleBracePlaceholders(
        "${baseUrl}/v1/query?filter={\"status\":4}"));
  }
}
