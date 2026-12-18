package com.zj.remote.digest;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import java.util.ArrayList;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

/**
 * 解析 HTTP 入口的摘要事件声明：@DigestEvent 优先，未标注的 com.zj 控制器按包名与方法名自动推导。
 *
 * @author guyuelan
 */
public class DigestSpecResolver {

  private static final String DEFAULT_SUBJECT_TYPE = "api";
  private static final String COMPANY_PACKAGE_PREFIX = "com.zj.";

  public AccessSpec resolve(HttpServletRequest request, HandlerMethod handlerMethod) {
    if (handlerMethod == null) {
      return null;
    }
    Class<?> beanType = handlerMethod.getBeanType();
    if (beanType == null || !beanType.getName().startsWith(COMPANY_PACKAGE_PREFIX)) {
      return null;
    }
    String methodName = handlerMethod.getMethod().getName();
    DigestEvent annotation = AnnotatedElementUtils.findMergedAnnotation(
        handlerMethod.getMethod(), DigestEvent.class);
    if (annotation == null) {
      annotation = AnnotatedElementUtils.findMergedAnnotation(beanType, DigestEvent.class);
    }
    Module module;
    String event;
    double sampleRate;
    if (annotation != null) {
      module = annotation.module();
      event = annotation.event();
      sampleRate = annotation.sampleRate();
    } else {
      module = inferModule(beanType);
      event = deriveEvent(module, beanType.getSimpleName(), methodName);
      sampleRate = 1.0D;
    }
    String subjectId = beanType.getSimpleName() + "#" + methodName;
    String subjectName = request == null
        ? subjectId : request.getMethod() + " " + request.getRequestURI();
    return AccessSpec.of(module, event)
        .sampleRate(sampleRate)
        .subject(DEFAULT_SUBJECT_TYPE, subjectId, subjectName);
  }

  Module inferModule(Class<?> beanType) {
    String name = beanType.getName();
    String simpleName = beanType.getSimpleName();
    if (name.startsWith("com.zj.demand.")) {
      return Module.WORKITEM;
    }
    if (name.startsWith("com.zj.feature.")) {
      return Module.FEATURE;
    }
    if (name.startsWith("com.zj.pipeline.")) {
      return Module.PIPELINE;
    }
    if (name.startsWith("com.zj.service.")) {
      return Module.SERVICE;
    }
    if (name.startsWith("com.zj.metrics.")) {
      return Module.METRICS;
    }
    if (name.startsWith("com.zj.auth.")) {
      if (simpleName.startsWith("User") || simpleName.startsWith("Group")
          || simpleName.startsWith("Role") || simpleName.startsWith("Resource")
          || simpleName.startsWith("Permission")) {
        return Module.USER;
      }
      return Module.AUTH;
    }
    if (name.startsWith("com.zj.client.")) {
      if (simpleName.contains("Task") || simpleName.contains("Pipeline")) {
        return Module.PIPELINE;
      }
      if (simpleName.contains("Feature") || simpleName.contains("Execute")) {
        return Module.FEATURE;
      }
      return Module.SYSTEM;
    }
    if (name.startsWith("com.zj.master.")) {
      if (simpleName.contains("Pipeline")) {
        return Module.PIPELINE;
      }
      if (simpleName.contains("Feature")) {
        return Module.FEATURE;
      }
      return Module.SYSTEM;
    }
    return Module.SYSTEM;
  }

  String deriveEvent(Module module, String controllerSimpleName, String methodName) {
    String moduleCode = module.code();
    String controller = camelToSnake(stripSuffix(controllerSimpleName));
    if (controller.startsWith(moduleCode + "_")) {
      controller = controller.substring(moduleCode.length() + 1);
    }
    String action = camelToSnake(methodName);
    if (controller.isEmpty() || controller.equals(moduleCode)) {
      return moduleCode + "." + action;
    }
    return moduleCode + "." + controller + "." + removeControllerTokens(controller, action);
  }

  /**
   * 方法名里已包含控制器名时去重，避免 demand + createDemand 推导出 demand.create_demand。
   */
  private static String removeControllerTokens(String controller, String action) {
    String[] controllerTokens = controller.split("_");
    String[] actionTokens = action.split("_");
    if (controllerTokens.length == 0 || actionTokens.length <= controllerTokens.length) {
      return action;
    }
    List<String> remaining = new ArrayList<>();
    int index = 0;
    while (index < actionTokens.length) {
      boolean matched = index + controllerTokens.length <= actionTokens.length;
      for (int offset = 0; matched && offset < controllerTokens.length; offset++) {
        if (!actionTokens[index + offset].equals(controllerTokens[offset])) {
          matched = false;
        }
      }
      if (matched) {
        index += controllerTokens.length;
      } else {
        remaining.add(actionTokens[index]);
        index++;
      }
    }
    if (remaining.isEmpty()) {
      return action;
    }
    return String.join("_", remaining);
  }

  private static String stripSuffix(String name) {
    if (name == null) {
      return "";
    }
    if (name.endsWith("Controller")) {
      return name.substring(0, name.length() - "Controller".length());
    }
    if (name.endsWith("Rest")) {
      return name.substring(0, name.length() - "Rest".length());
    }
    return name;
  }

  static String camelToSnake(String value) {
    if (value == null || value.isEmpty()) {
      return "";
    }
    int length = value.length();
    StringBuilder result = new StringBuilder(length + 8);
    for (int i = 0; i < length; i++) {
      char current = value.charAt(i);
      if (Character.isUpperCase(current)) {
        if (i > 0) {
          char previous = value.charAt(i - 1);
          char next = i + 1 < length ? value.charAt(i + 1) : '\0';
          if (Character.isLowerCase(previous) || Character.isDigit(previous)
              || (Character.isUpperCase(previous) && Character.isLowerCase(next))) {
            result.append('_');
          }
        }
        result.append(Character.toLowerCase(current));
      } else {
        result.append(current);
      }
    }
    return result.toString();
  }
}
