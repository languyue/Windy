package com.zj.remote.trace;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.utils.TraceUtils;
import java.util.concurrent.atomic.AtomicReference;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * 链路追踪过滤器测试：traceId 透传/生成、响应头回写与请求结束后上下文清理。
 *
 * @author guyuelan
 */
public class TidInterceptorTest {

  private final TidInterceptor interceptor = new TidInterceptor();

  @AfterEach
  void tearDown() {
    TraceUtils.removeTrace();
  }

  @Test
  void shouldReuseIncomingTraceIdAndClearAfterRequest() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(TidInterceptor.HTTP_HEADER_TRACE_ID, "trace-abc");
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> inside = new AtomicReference<>();
    FilterChain chain = (req, res) -> inside.set(TraceUtils.getTraceId());

    interceptor.doFilter(request, response, chain);

    assertEquals("trace-abc", inside.get());
    assertEquals("trace-abc", response.getHeader(TidInterceptor.HTTP_HEADER_TRACE_ID));
    assertNull(TraceUtils.getTraceId());
  }

  @Test
  void shouldGenerateTraceIdWhenHeaderMissing() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> inside = new AtomicReference<>();
    FilterChain chain = (req, res) -> inside.set(TraceUtils.getTraceId());

    interceptor.doFilter(request, response, chain);

    String generated = response.getHeader(TidInterceptor.HTTP_HEADER_TRACE_ID);
    assertNotNull(generated);
    assertEquals(32, generated.length());
    assertTrue(generated.matches("[0-9a-f]{32}"));
    assertEquals(generated, inside.get());
    assertNull(TraceUtils.getTraceId());
  }

  @Test
  void shouldGenerateTraceIdWhenHeaderBlank() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(TidInterceptor.HTTP_HEADER_TRACE_ID, "   ");
    MockHttpServletResponse response = new MockHttpServletResponse();
    FilterChain chain = (req, res) -> {
    };

    interceptor.doFilter(request, response, chain);

    String generated = response.getHeader(TidInterceptor.HTTP_HEADER_TRACE_ID);
    assertNotNull(generated);
    assertTrue(generated.matches("[0-9a-f]{32}"));
  }

  @Test
  void shouldClearTraceIdWhenChainThrows() {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(TidInterceptor.HTTP_HEADER_TRACE_ID, "trace-error");
    MockHttpServletResponse response = new MockHttpServletResponse();
    FilterChain chain = (req, res) -> {
      throw new ServletException("boom");
    };

    assertThrows(ServletException.class,
        () -> interceptor.doFilter(request, response, chain));

    assertEquals("trace-error", response.getHeader(TidInterceptor.HTTP_HEADER_TRACE_ID));
    assertNull(TraceUtils.getTraceId());
  }
}
