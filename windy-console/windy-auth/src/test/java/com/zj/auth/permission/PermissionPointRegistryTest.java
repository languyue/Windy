package com.zj.auth.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * 控制器权限点扫描与请求解析。
 *
 * @author guyuelan
 */
public class PermissionPointRegistryTest {

  private ApplicationContext applicationContext;

  private RequestMappingHandlerMapping handlerMapping;

  private PermissionPointRegistry registry;

  @BeforeEach
  void setUp() {
    applicationContext = mock(ApplicationContext.class);
    handlerMapping = mock(RequestMappingHandlerMapping.class);
    when(applicationContext.getBean(RequestMappingHandlerMapping.class)).thenReturn(handlerMapping);
    registry = new PermissionPointRegistry(applicationContext);
  }

  @Test
  void shouldResolveAnnotationByHttpMethod() throws Exception {
    Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
    handlers.put(RequestMappingInfo.paths("/v1/devops/pipeline/{pipelineId}")
        .methods(RequestMethod.POST).build(), handlerMethod("execute"));
    handlers.put(RequestMappingInfo.paths("/v1/devops/pipeline/{pipelineId}")
        .methods(RequestMethod.GET).build(), handlerMethod("read"));
    when(handlerMapping.getHandlerMethods()).thenReturn(handlers);

    registry.initialize();

    assertEquals(PermissionPoint.PIPELINE_EXECUTE,
        registry.resolve("/v1/devops/pipeline/p1", "POST"));
    assertEquals(PermissionPoint.PIPELINE_READ,
        registry.resolve("/v1/devops/pipeline/p1", "GET"));
    assertNull(registry.resolve("/v1/devops/pipeline/p1", "DELETE"));
    assertNull(registry.resolve("/v1/devops/other", "GET"));
  }

  @Test
  void shouldPreferMoreSpecificPattern() throws Exception {
    Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
    handlers.put(RequestMappingInfo.paths("/v1/devops/feature/{featureId}")
        .methods(RequestMethod.GET).build(), handlerMethod("read"));
    handlers.put(RequestMappingInfo.paths("/v1/devops/feature/special")
        .methods(RequestMethod.GET).build(), handlerMethod("special"));
    when(handlerMapping.getHandlerMethods()).thenReturn(handlers);

    registry.initialize();

    assertEquals(PermissionPoint.PIPELINE_READ,
        registry.resolve("/v1/devops/feature/p1", "GET"));
    assertEquals(PermissionPoint.FEATURE_EXECUTE,
        registry.resolve("/v1/devops/feature/special", "GET"),
        "精确路径优先于路径变量模式");
  }

  @Test
  void shouldUseClassLevelDefaultAndAllowMethodOverride() throws Exception {
    Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
    handlers.put(RequestMappingInfo.paths("/v1/devops/class-default")
        .methods(RequestMethod.GET).build(), handlerMethodOf(TypeDefaultController.class, "read"));
    handlers.put(RequestMappingInfo.paths("/v1/devops/class-override")
        .methods(RequestMethod.POST).build(),
        handlerMethodOf(TypeDefaultController.class, "write"));
    when(handlerMapping.getHandlerMethods()).thenReturn(handlers);

    registry.initialize();

    assertEquals(PermissionPoint.AUTH_READ,
        registry.resolve("/v1/devops/class-default", "GET"));
    assertEquals(PermissionPoint.AUTH_WRITE,
        registry.resolve("/v1/devops/class-override", "POST"));
  }

  @Test
  void shouldMapHeadToGetAndSkipUnannotatedController() throws Exception {
    Map<RequestMappingInfo, HandlerMethod> handlers = new LinkedHashMap<>();
    handlers.put(RequestMappingInfo.paths("/v1/devops/items/{id}")
        .methods(RequestMethod.GET).build(), handlerMethod("read"));
    handlers.put(RequestMappingInfo.paths("/v1/devops/unannotated")
        .methods(RequestMethod.GET).build(),
        handlerMethodOf(UnannotatedController.class, "index"));
    when(handlerMapping.getHandlerMethods()).thenReturn(handlers);

    registry.initialize();

    assertEquals(PermissionPoint.PIPELINE_READ,
        registry.resolve("/v1/devops/items/1", "HEAD"));
    assertNull(registry.resolve("/v1/devops/unannotated", "GET"));
  }

  private HandlerMethod handlerMethod(String methodName) throws Exception {
    Method method = TestController.class.getMethod(methodName);
    return new HandlerMethod(new TestController(), method);
  }

  private HandlerMethod handlerMethodOf(Class<?> type, String methodName) throws Exception {
    Method method = type.getMethod(methodName);
    return new HandlerMethod(type.getDeclaredConstructor().newInstance(), method);
  }

  public static class TestController {

    @RequiresPermission(PermissionPoint.PIPELINE_READ)
    public void read() {
    }

    @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
    public void execute() {
    }

    @RequiresPermission(PermissionPoint.FEATURE_EXECUTE)
    public void special() {
    }
  }

  @RequiresPermission(PermissionPoint.AUTH_READ)
  public static class TypeDefaultController {

    public void read() {
      write();
    }

    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public void write() {
    }
  }

  public static class UnannotatedController {

    public void index() {
    }
  }
}
