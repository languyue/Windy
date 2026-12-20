package com.zj.auth.audit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.contract.support.exception.CommonException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 控制器类级/方法级操作审计切面。
 *
 * @author guyuelan
 */
public class AuditOperationAspectTest {

  private AuditService auditService;

  private DemoController proxy;

  @BeforeEach
  void setUp() {
    auditService = mock(AuditService.class);
    when(auditService.serializeDetail(any())).thenReturn("{\"masked\":true}");
    AspectJProxyFactory factory = new AspectJProxyFactory(new DemoController());
    factory.addAspect(new AuditOperationAspect(auditService));
    proxy = factory.getProxy();
  }

  @AfterEach
  void tearDown() {
    RequestContextHolder.resetRequestAttributes();
  }

  @Test
  void classLevelAuditShouldRecordWriteRequestWithAutoAction() {
    bindRequest("POST");

    assertEquals("created:alpha", proxy.createDemo("alpha"));

    AuditEvent event = captureEvent();
    assertEquals(AuditCategory.WORKITEM, event.getCategory());
    assertEquals("workitem.demo.create-demo", event.getAction());
    assertEquals(AuditOutcome.SUCCESS, event.getOutcome());
    assertEquals(AuditRiskLevel.MEDIUM, event.getRiskLevel());
    assertEquals("DEMO", event.getTargetType());
    assertNull(event.getTargetId());
    assertEquals("{\"masked\":true}", event.getDetail());
  }

  @Test
  void classLevelAuditShouldSkipReadRequestAndMissingRequest() {
    bindRequest("GET");
    assertEquals("id-1", proxy.queryDemo("id-1"));

    RequestContextHolder.resetRequestAttributes();
    assertEquals("id-2", proxy.queryDemo("id-2"));

    verify(auditService, never()).record(any());
  }

  @Test
  void methodLevelAuditShouldOverrideAndFallbackClassTargetType() {
    // 方法级声明不要求存在 HTTP 请求上下文
    proxy.deleteDemo("demo-9");

    AuditEvent event = captureEvent();
    assertEquals(AuditCategory.WORKITEM, event.getCategory());
    assertEquals("workitem.demo.delete-demo", event.getAction());
    assertEquals(AuditRiskLevel.HIGH, event.getRiskLevel());
    assertEquals("DEMO", event.getTargetType());
    assertEquals("demo-9", event.getTargetId());
  }

  @Test
  void methodLevelAuditShouldRecordGetRequestWithExplicitAction() {
    bindRequest("GET");

    assertEquals("csv", proxy.exportDemo());

    AuditEvent event = captureEvent();
    assertEquals("workitem.demo.export", event.getAction());
    assertEquals(AuditOutcome.SUCCESS, event.getOutcome());
    assertEquals("DEMO", event.getTargetType());
  }

  @Test
  void ignoredMethodShouldNotBeAudited() {
    bindRequest("POST");

    proxy.internalCallback();

    verify(auditService, never()).record(any());
  }

  @Test
  void failureShouldRecordFailureAndRethrow() {
    bindRequest("POST");

    IllegalStateException exception = assertThrows(IllegalStateException.class,
        () -> proxy.failingDemo());

    assertEquals("boom", exception.getMessage());
    AuditEvent event = captureEvent();
    assertEquals(AuditOutcome.FAILURE, event.getOutcome());
    assertEquals("workitem.demo.failing-demo", event.getAction());
    assertEquals("boom", event.getErrorMessage());
  }

  @Test
  void commonExceptionShouldRecordErrorCode() {
    bindRequest("POST");

    assertThrows(CommonException.class, () -> proxy.commonExceptionDemo());

    AuditEvent event = captureEvent();
    assertEquals(AuditOutcome.FAILURE, event.getOutcome());
    assertEquals("E1001", event.getErrorCode());
    assertEquals("bad param", event.getErrorMessage());
  }

  @Test
  void accessDeniedShouldRecordDenied() {
    bindRequest("DELETE");

    assertThrows(AccessDeniedException.class, () -> proxy.deniedDemo("demo-1"));

    AuditEvent event = captureEvent();
    assertEquals(AuditOutcome.DENIED, event.getOutcome());
    assertEquals("demo-1", event.getTargetId());
  }

  @Test
  void auditFailureShouldNotBreakBusinessFlow() {
    bindRequest("POST");
    doThrow(new IllegalStateException("audit down")).when(auditService).record(any());

    assertEquals("created:beta", proxy.createDemo("beta"));
  }

  private void bindRequest(String method) {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.setMethod(method);
    request.setRequestURI("/v1/devops/demo");
    RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
  }

  private AuditEvent captureEvent() {
    ArgumentCaptor<AuditEvent> captor = ArgumentCaptor.forClass(AuditEvent.class);
    verify(auditService).record(captor.capture());
    return captor.getValue();
  }

  @AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.demo", targetType = "DEMO")
  public static class DemoController {

    public String createDemo(String name) {
      return "created:" + name;
    }

    public String queryDemo(String id) {
      return id;
    }

    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH,
        targetId = "#p0")
    public void deleteDemo(String id) {
    }

    @AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.demo.export")
    public String exportDemo() {
      return "csv";
    }

    @AuditIgnore
    public void internalCallback() {
    }

    public void failingDemo() {
      throw new IllegalStateException("boom");
    }

    public void commonExceptionDemo() {
      throw new CommonException("E1001", "bad param", 400);
    }

    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH,
        targetId = "#p0")
    public void deniedDemo(String id) {
      throw new AccessDeniedException("denied");
    }
  }
}
