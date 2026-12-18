package com.zj.remote.digest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestErrors;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.DigestSettings;
import com.zj.common.digest.Module;
import com.zj.common.digest.Outcome;
import java.util.Collections;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.method.HandlerMethod;

/**
 * HTTP 入口拦截器守卫：preHandle 开启上下文并解析操作人，afterCompletion 记录异常并关闭，排除路径/OPTIONS 跳过。
 *
 * @author guyuelan
 */
public class DigestHandlerInterceptorTest {

  @AfterEach
  void tearDown() {
    DigestContextHolder.clear();
    DigestSettings.reset();
    DigestErrors.clear();
  }

  @Test
  void preHandleShouldOpenContextAndFillActor() throws Exception {
    DigestHandlerInterceptor interceptor = new DigestHandlerInterceptor(
        Collections.singletonList(context -> context.actor("u-1", "tester")));
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demands");
    MockHttpServletResponse response = new MockHttpServletResponse();
    HandlerMethod handlerMethod = new HandlerMethod(new TestController(),
        TestController.class.getMethod("create"));
    assertTrue(interceptor.preHandle(request, response, handlerMethod));
    DigestContext context = DigestContextHolder.current();
    assertNotNull(context);
    assertEquals("workitem.demand.create", context.getEvent());
    assertEquals("u-1", context.getActorId());
    assertEquals("tester", context.getActorName());
    interceptor.afterCompletion(request, response, handlerMethod, null);
    assertTrue(context.isEmitted());
    assertEquals(Outcome.SUCCESS, context.getOutcome());
    assertNull(DigestContextHolder.current());
  }

  @Test
  void afterCompletionShouldRecordException() throws Exception {
    DigestHandlerInterceptor interceptor = new DigestHandlerInterceptor(Collections.emptyList());
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demands");
    MockHttpServletResponse response = new MockHttpServletResponse();
    HandlerMethod handlerMethod = new HandlerMethod(new TestController(),
        TestController.class.getMethod("create"));
    assertTrue(interceptor.preHandle(request, response, handlerMethod));
    DigestContext context = DigestContextHolder.current();
    assertNotNull(context);
    interceptor.afterCompletion(request, response, handlerMethod, new IllegalStateException("boom"));
    assertEquals(Outcome.FAILURE, context.getOutcome());
    assertEquals(DigestSettings.getFallbackFailureCode(), context.getErrorCode());
    assertEquals("boom", context.getErrorMsg());
    assertTrue(context.isEmitted());
    assertNull(DigestContextHolder.current());
  }

  @Test
  void excludedPathAndOptionsShouldBeSkipped() throws Exception {
    DigestHandlerInterceptor interceptor = new DigestHandlerInterceptor(Collections.emptyList());
    HandlerMethod handlerMethod = new HandlerMethod(new TestController(),
        TestController.class.getMethod("create"));
    MockHttpServletRequest excluded = new MockHttpServletRequest("GET", "/actuator/health");
    assertTrue(interceptor.preHandle(excluded, new MockHttpServletResponse(), handlerMethod));
    assertNull(DigestContextHolder.current());

    MockHttpServletRequest options = new MockHttpServletRequest("OPTIONS", "/demands");
    assertTrue(interceptor.preHandle(options, new MockHttpServletResponse(), handlerMethod));
    assertNull(DigestContextHolder.current());
  }

  static class TestController {
    @DigestEvent(module = Module.WORKITEM, event = "workitem.demand.create")
    public String create() {
      return "ok";
    }
  }
}
