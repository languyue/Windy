package com.zj.starter.config;

import com.zj.remote.trace.TidInterceptor;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

/**
 * 跨域配置。
 *
 * <p>前端通过 Authorization 头携带登录态且不依赖 Cookie，默认允许任意来源；
 * 可通过 windy.cors.allowed-origins 收敛为指定来源列表（逗号分隔）。</p>
 *
 * <p>使用独立 CorsFilter 并指定最高优先级，确保 OPTIONS 预检请求在
 * Spring Security 鉴权过滤器之前完成，同时暴露 REQUEST-TRACE-ID 响应头供前端读取。</p>
 *
 * @author guyuelan
 */
@Configuration
public class CorsConfig {

  @Value("${windy.cors.allowed-origins:*}")
  private String allowedOrigins;

  @Bean
  public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
    CorsConfiguration configuration = new CorsConfiguration();
    configuration.setAllowedOrigins(resolveAllowedOrigins());
    configuration.setAllowedMethods(
        Arrays.asList("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
    configuration.setAllowedHeaders(Arrays.asList(
        "Authorization",
        "Content-Type",
        "Accept",
        "X-Requested-With",
        TidInterceptor.HTTP_HEADER_TRACE_ID));
    // 后端会把本次链路的 traceId 回写到响应头，需要暴露给浏览器前端才能读取
    configuration.setExposedHeaders(
        Collections.singletonList(TidInterceptor.HTTP_HEADER_TRACE_ID));
    configuration.setAllowCredentials(false);
    configuration.setMaxAge(3600L);

    UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
    source.registerCorsConfiguration("/**", configuration);

    FilterRegistrationBean<CorsFilter> registration =
        new FilterRegistrationBean<>(new CorsFilter(source));
    registration.setName("corsFilter");
    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
    return registration;
  }

  private List<String> resolveAllowedOrigins() {
    return Arrays.stream(allowedOrigins.split(","))
        .map(String::trim)
        .filter(origin -> !origin.isEmpty())
        .collect(Collectors.toList());
  }
}
