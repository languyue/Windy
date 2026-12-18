package com.zj.remote.digest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.method.HandlerMethod;

/**
 * HTTP 摘要事件解析守卫：@DigestEvent 优先、未标注控制器自动推导、非 com.zj 控制器忽略。
 *
 * @author guyuelan
 */
public class DigestSpecResolverTest {

  private final DigestSpecResolver resolver = new DigestSpecResolver();

  @Test
  void annotationShouldOverrideAutoDerivation() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demands");
    HandlerMethod handlerMethod = new HandlerMethod(new AnnotatedController(),
        AnnotatedController.class.getMethod("createDemand", String.class));
    AccessSpec spec = resolver.resolve(request, handlerMethod);
    assertNotNull(spec);
    assertEquals(Module.WORKITEM, spec.getModule());
    assertEquals("workitem.demand.create", spec.getEvent());
    assertEquals(0.25D, spec.getSampleRate());
    assertEquals("api", spec.getSubjectType());
    assertEquals("AnnotatedController#createDemand", spec.getSubjectId());
    assertEquals("POST /demands", spec.getSubjectName());
  }

  @Test
  void unannotatedControllerShouldDeriveModuleAndEvent() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/auto");
    HandlerMethod handlerMethod = new HandlerMethod(new AutoDerivedController(),
        AutoDerivedController.class.getMethod("doThing"));
    AccessSpec spec = resolver.resolve(request, handlerMethod);
    assertNotNull(spec);
    assertEquals(Module.SYSTEM, spec.getModule());
    assertEquals("system.auto_derived.do_thing", spec.getEvent());
    assertEquals(1.0D, spec.getSampleRate());
    assertEquals("GET /auto", spec.getSubjectName());
  }

  @Test
  void classLevelAnnotationShouldApplyWhenMethodNotAnnotated() throws Exception {
    HandlerMethod handlerMethod = new HandlerMethod(new ClassAnnotatedController(),
        ClassAnnotatedController.class.getMethod("list"));
    AccessSpec spec = resolver.resolve(null, handlerMethod);
    assertNotNull(spec);
    assertEquals(Module.METRICS, spec.getModule());
    assertEquals("metrics.overview.list", spec.getEvent());
    assertEquals("ClassAnnotatedController#list", spec.getSubjectId());
    assertEquals("ClassAnnotatedController#list", spec.getSubjectName());
  }

  @Test
  void nonCompanyControllerShouldBeIgnored() throws Exception {
    HandlerMethod handlerMethod = new HandlerMethod(new Object(), "toString");
    assertNull(resolver.resolve(null, handlerMethod));
    assertNull(resolver.resolve(null, null));
  }

  @Test
  void deriveEventShouldNormalizeSuffixPrefixAndCamelCase() {
    assertEquals("workitem.demand.create",
        resolver.deriveEvent(Module.WORKITEM, "DemandRest", "createDemand"));
    assertEquals("workitem.bug.update",
        resolver.deriveEvent(Module.WORKITEM, "BugController", "updateBug"));
    assertEquals("pipeline.execute",
        resolver.deriveEvent(Module.PIPELINE, "PipelineRest", "execute"));
    assertEquals("system.task_result_notify.notify_event",
        resolver.deriveEvent(Module.SYSTEM, "TaskResultNotifyRest", "notifyEvent"));
  }

  @Test
  void camelToSnakeShouldHandleAcronymsAndDigits() {
    assertEquals("create_api_profile", DigestSpecResolver.camelToSnake("createAPIProfile"));
    assertEquals("v2_token_create", DigestSpecResolver.camelToSnake("v2TokenCreate"));
    assertEquals("", DigestSpecResolver.camelToSnake(null));
  }

  static class AnnotatedController {
    @DigestEvent(module = Module.WORKITEM, event = "workitem.demand.create", sampleRate = 0.25D)
    public String createDemand(String title) {
      return title;
    }
  }

  static class AutoDerivedController {
    public String doThing() {
      return "ok";
    }
  }

  @DigestEvent(module = Module.METRICS, event = "metrics.overview.list")
  static class ClassAnnotatedController {
    public String list() {
      return "ok";
    }
  }
}
