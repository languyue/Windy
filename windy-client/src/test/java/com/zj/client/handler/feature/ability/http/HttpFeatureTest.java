package com.zj.client.handler.feature.ability.http;

import com.sun.net.httpserver.HttpServer;
import com.zj.plugin.loader.ExecuteDetailVo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * HTTP 请求执行点的空值防御与参数校验回归
 *
 * @author guyuelan
 */
public class HttpFeatureTest {

  private HttpServer server;

  private String url;

  @BeforeEach
  void startServer() throws Exception {
    server = HttpServer.create(new InetSocketAddress(0), 0);
    server.createContext("/ping", exchange -> {
      byte[] body = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
      exchange.sendResponseHeaders(200, body.length);
      try (OutputStream os = exchange.getResponseBody()) {
        os.write(body);
      }
    });
    server.start();
    url = "http://127.0.0.1:" + server.getAddress().getPort() + "/ping";
  }

  @AfterEach
  void stopServer() {
    if (Objects.nonNull(server)) {
      server.stop(0);
    }
  }

  @Test
  void nullHeadersShouldBeTreatedAsEmpty() {
    ExecuteDetailVo detail = new HttpFeature().startHttp(url, "GET", null, null);

    assertTrue(detail.responseStatus(), "headers 为 null 时应按空请求头处理而不是抛 NPE");
  }

  @Test
  void postWithNullBodyShouldNotFail() {
    ExecuteDetailVo detail = new HttpFeature().startHttp(url, "post", null, null);

    assertTrue(detail.responseStatus(), "body 为 null 时不应导致执行失败");
  }

  @Test
  void blankMethodShouldReturnReadableError() {
    ExecuteDetailVo detail = new HttpFeature().startHttp(url, " ", null, null);

    assertFalse(detail.responseStatus());
    assertEquals("http method is empty", detail.getResponseDetailVo().getErrorMessage());
  }

  @Test
  void unsupportedMethodShouldReturnReadableError() {
    ExecuteDetailVo detail = new HttpFeature().startHttp(url, "PATCH", null, null);

    assertFalse(detail.responseStatus());
    assertEquals("unsupported http method: PATCH", detail.getResponseDetailVo().getErrorMessage());
  }

  @Test
  void blankUrlShouldReturnReadableError() {
    ExecuteDetailVo detail = new HttpFeature().startHttp(" ", "GET", null, null);

    assertFalse(detail.responseStatus());
    assertEquals("http url is empty", detail.getResponseDetailVo().getErrorMessage());
  }
}
