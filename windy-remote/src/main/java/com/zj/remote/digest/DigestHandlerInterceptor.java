package com.zj.remote.digest;

import com.zj.common.digest.AccessSpec;
import com.zj.common.digest.DigestAccess;
import com.zj.common.digest.DigestActorProvider;
import com.zj.common.digest.DigestContext;
import com.zj.common.digest.DigestContextHolder;
import com.zj.common.digest.DigestSettings;
import java.util.Collections;
import java.util.List;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.util.AntPathMatcher;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * HTTP 摘要日志入口拦截器：preHandle 开启/复用上下文并解析操作人，afterCompletion 记录异常并关闭发射。
 *
 * @author guyuelan
 */
public class DigestHandlerInterceptor implements HandlerInterceptor {

  static final String DIGEST_CTX_ATTR = DigestHandlerInterceptor.class.getName() + ".DIGEST_CTX";

  private final DigestSpecResolver specResolver = new DigestSpecResolver();
  private final List<DigestActorProvider> actorProviders;
  private final AntPathMatcher pathMatcher = new AntPathMatcher();

  public DigestHandlerInterceptor(List<DigestActorProvider> actorProviders) {
    this.actorProviders = actorProviders == null ? Collections.emptyList() : actorProviders;
  }

  @Override
  public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
    if (!DigestSettings.isEnabled()) {
      return true;
    }
    if (HttpMethod.OPTIONS.matches(request.getMethod())) {
      return true;
    }
    if (!(handler instanceof HandlerMethod)) {
      return true;
    }
    if (isExcluded(request) || request.getAttribute(DIGEST_CTX_ATTR) != null) {
      return true;
    }
    AccessSpec spec = specResolver.resolve(request, (HandlerMethod) handler);
    if (spec == null) {
      return true;
    }
    DigestContext context = DigestAccess.open(spec);
    if (context == null) {
      return true;
    }
    for (DigestActorProvider actorProvider : actorProviders) {
      try {
        actorProvider.fill(context);
      } catch (Throwable ignored) {
        // 操作人解析失败不影响请求
      }
    }
    request.setAttribute(DIGEST_CTX_ATTR, context);
    return true;
  }

  @Override
  public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler,
      Exception ex) {
    Object attribute = request.getAttribute(DIGEST_CTX_ATTR);
    if (attribute == null) {
      return;
    }
    request.removeAttribute(DIGEST_CTX_ATTR);
    if (!(attribute instanceof DigestContext)) {
      return;
    }
    DigestContext context = (DigestContext) attribute;
    try {
      if (ex != null) {
        DigestAccess.recordThrowable(context, ex);
      }
      DigestAccess.close(context);
    } finally {
      if (DigestContextHolder.current() == context) {
        DigestContextHolder.clear();
      }
    }
  }

  private boolean isExcluded(HttpServletRequest request) {
    List<String> excludes = DigestSettings.getExcludePaths();
    if (excludes == null || excludes.isEmpty()) {
      return false;
    }
    String path = request.getRequestURI();
    for (String pattern : excludes) {
      if (pathMatcher.match(pattern, path)) {
        return true;
      }
    }
    return false;
  }
}
