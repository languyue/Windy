package com.zj.starter.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.filter.CorsFilter;

/**
 * 跨域配置测试：锁定独立 CorsFilter 最高优先级注册、指定来源解析与预检响应头，
 * 以及 traceId 响应头暴露和不携带凭证语义。
 *
 * @author guyuelan
 */
public class CorsConfigTest {

  @Test
  void corsFilterShouldAllowConfiguredOriginAndExposeTraceHeader() throws Exception {
    CorsConfig config = new CorsConfig();
    ReflectionTestUtils.setField(config, "allowedOrigins",
        "https://a.example.com, https://b.example.com ,");

    FilterRegistrationBean<CorsFilter> registration = config.corsFilterRegistration();

    assertEquals(Ordered.HIGHEST_PRECEDENCE, registration.getOrder());
    MockHttpServletRequest request = preflightRequest("https://a.example.com");
    MockHttpServletResponse response = new MockHttpServletResponse();

    registration.getFilter().doFilter(request, response, new MockFilterChain());

    assertEquals(200, response.getStatus());
    assertEquals("https://a.example.com",
        response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    assertEquals("3600", response.getHeader(HttpHeaders.ACCESS_CONTROL_MAX_AGE));
    assertTrue(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS).contains("GET"));
    assertTrue(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_METHODS).contains("OPTIONS"));
    assertTrue(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS).contains("Authorization"));
    assertTrue(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_HEADERS).contains("REQUEST-TRACE-ID"));
    assertEquals("REQUEST-TRACE-ID", response.getHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS));
    assertNull(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
  }

  @Test
  void corsFilterShouldRejectOriginOutsideConfiguredList() throws Exception {
    CorsConfig config = new CorsConfig();
    ReflectionTestUtils.setField(config, "allowedOrigins", "https://a.example.com");
    MockHttpServletRequest request = preflightRequest("https://evil.example.com");
    MockHttpServletResponse response = new MockHttpServletResponse();

    config.corsFilterRegistration().getFilter()
        .doFilter(request, response, new MockFilterChain());

    assertEquals(403, response.getStatus());
    assertNull(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
  }

  @Test
  void corsFilterShouldAllowAnyOriginWhenConfiguredWithWildcard() throws Exception {
    CorsConfig config = new CorsConfig();
    ReflectionTestUtils.setField(config, "allowedOrigins", "*");
    MockHttpServletRequest request = preflightRequest("https://any.example.com");
    MockHttpServletResponse response = new MockHttpServletResponse();

    config.corsFilterRegistration().getFilter()
        .doFilter(request, response, new MockFilterChain());

    assertEquals(200, response.getStatus());
    assertNotNull(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
    assertNull(response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
  }

  @Test
  void resolveAllowedOriginsShouldTrimAndIgnoreEmptyValues() throws Exception {
    CorsConfig config = new CorsConfig();
    ReflectionTestUtils.setField(config, "allowedOrigins", " https://a.example.com ,, https://b.example.com ");
    MockHttpServletRequest request = preflightRequest("https://b.example.com");
    MockHttpServletResponse response = new MockHttpServletResponse();

    config.corsFilterRegistration().getFilter()
        .doFilter(request, response, new MockFilterChain());

    assertEquals(200, response.getStatus());
    assertEquals("https://b.example.com",
        response.getHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN));
  }

  private MockHttpServletRequest preflightRequest(String origin) {
    MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/v1/test");
    request.addHeader(HttpHeaders.ORIGIN, origin);
    request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "GET");
    request.addHeader(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, REQUEST-TRACE-ID");
    return request;
  }
}
