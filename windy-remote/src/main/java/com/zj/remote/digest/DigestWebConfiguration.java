package com.zj.remote.digest;

import com.zj.common.digest.DigestActorProvider;
import com.zj.common.digest.DigestErrors;
import com.zj.common.digest.DigestSettings;
import com.zj.contract.support.exception.ErrorCode;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * HTTP 摘要日志装配：读取 windy.digest.* 配置、注册拦截器与契约错误映射。
 *
 * @author guyuelan
 */
@Configuration
public class DigestWebConfiguration implements WebMvcConfigurer {

  private static final ContractDigestErrorMapper CONTRACT_ERROR_MAPPER = new ContractDigestErrorMapper();

  private final List<DigestActorProvider> actorProviders;

  public DigestWebConfiguration(Environment environment,
      ObjectProvider<DigestActorProvider> actorProviders) {
    configureSettings(environment);
    this.actorProviders = actorProviders.stream().collect(Collectors.toList());
    DigestErrors.register(CONTRACT_ERROR_MAPPER);
  }

  @Override
  public void addInterceptors(InterceptorRegistry registry) {
    registry.addInterceptor(new DigestHandlerInterceptor(actorProviders))
        .addPathPatterns("/**")
        .order(Ordered.HIGHEST_PRECEDENCE + 100);
  }

  private void configureSettings(Environment environment) {
    boolean enabled = environment.getProperty("windy.digest.enabled", Boolean.class, Boolean.TRUE);
    String app = environment.getProperty("windy.digest.app",
        environment.getProperty("spring.application.name", "windy"));
    String env = environment.getProperty("windy.digest.env",
        environment.getProperty("spring.profiles.active", "dev"));
    if (env != null && env.contains(",")) {
      env = env.substring(0, env.indexOf(','));
    }
    double defaultRate = environment.getProperty("windy.digest.sample.default-rate", Double.class, 1.0D);
    int maxMetrics = environment.getProperty("windy.digest.max-metrics-per-event", Integer.class, 20);
    int maxAttrs = environment.getProperty("windy.digest.max-attrs-per-event", Integer.class, 20);
    String fallbackFailureCode = environment.getProperty("windy.digest.fallback-error-code",
        ErrorCode.ERROR.getCode());
    String fallbackRejectCode = environment.getProperty("windy.digest.fallback-reject-code",
        ErrorCode.PARAM_VALIDATE_ERROR.getCode());
    List<String> excludePaths = Binder.get(environment)
        .bind("windy.digest.exclude-paths", Bindable.listOf(String.class))
        .orElse(Collections.emptyList());
    DigestSettings.configure(enabled, app, env, defaultRate, maxMetrics, maxAttrs,
        fallbackFailureCode, fallbackRejectCode, excludePaths);
  }
}
