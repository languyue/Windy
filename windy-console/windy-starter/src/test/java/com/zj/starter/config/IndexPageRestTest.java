package com.zj.starter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/**
 * 首页入口测试：锁定根路径转发到 index.html。
 *
 * @author guyuelan
 */
public class IndexPageRestTest {

  @Test
  void indexShouldForwardToIndexHtml() {
    assertEquals("forward:/index.html", new IndexPageRest().index());
  }
}
