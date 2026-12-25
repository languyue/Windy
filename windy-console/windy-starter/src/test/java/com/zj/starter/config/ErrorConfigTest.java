package com.zj.starter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.web.server.ErrorPage;
import org.springframework.boot.web.server.ErrorPageRegistry;
import org.springframework.http.HttpStatus;

/**
 * 错误页配置测试：锁定 404 统一转发到前端入口页。
 *
 * @author guyuelan
 */
public class ErrorConfigTest {

  @Test
  void registerErrorPagesShouldMapNotFoundToIndexHtml() {
    ErrorConfig config = new ErrorConfig();
    ErrorPageRegistry registry = mock(ErrorPageRegistry.class);

    config.registerErrorPages(registry);

    ArgumentCaptor<ErrorPage> captor = ArgumentCaptor.forClass(ErrorPage.class);
    verify(registry).addErrorPages(captor.capture());
    assertEquals(HttpStatus.NOT_FOUND, captor.getValue().getStatus());
    assertEquals("/index.html", captor.getValue().getPath());
  }
}
