package com.zj.remote.trace;

import com.zj.common.utils.TraceUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import javax.servlet.Filter;
import javax.servlet.FilterChain;
import javax.servlet.ServletException;
import javax.servlet.ServletRequest;
import javax.servlet.ServletResponse;
import javax.servlet.annotation.WebFilter;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.UUID;

/**
 * @author guyuelan
 * @since 2023/6/26
 */
@Component
@WebFilter(urlPatterns = "/**", filterName = "requestTraceFilter")
public class TidInterceptor implements Filter {

  public static final String HTTP_HEADER_TRACE_ID = "REQUEST-TRACE-ID";

  @Override
  public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain) throws IOException, ServletException {
    try {
      HttpServletRequest httpRequest = (HttpServletRequest) request;
      String tid = httpRequest.getHeader(HTTP_HEADER_TRACE_ID);
      if (StringUtils.isBlank(tid)) {
        tid = UUID.randomUUID().toString().replace("-","");
      }
      TraceUtils.putTrace(tid);
      // 回写响应头，调用方（前端/接口调试）报错时可直接拿到 traceId 反馈排查
      ((HttpServletResponse) response).setHeader(HTTP_HEADER_TRACE_ID, tid);
      chain.doFilter(request, response);
    } finally {
      // 清除MDC的traceId值，确保在请求结束后不会影响其他请求的日志
      TraceUtils.removeTrace();
    }
  }
}
