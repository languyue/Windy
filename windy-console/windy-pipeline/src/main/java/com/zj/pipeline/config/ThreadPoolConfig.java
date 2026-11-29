package com.zj.pipeline.config;

import com.zj.common.adapter.pool.WindyThreadPool;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

/**
 * @author guyuelan
 * @since 2023/4/14
 */
@Slf4j
@Configuration
public class ThreadPoolConfig {

  /**
   * git 推送事件触发的流水线执行。丢弃队列会把一次 push 对应的流水线静默吞掉，
   * 所以队列满时直接拒绝，让上游（git 服务或调用方）感知到失败并重试
   */
  @Bean("webHookExecutorPool")
  public Executor getWebHookExecutor() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    windyThreadPool.setCorePoolSize(10);
    windyThreadPool.setMaxPoolSize(20);
    windyThreadPool.setTimeout(600L);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("web-hook-thread-");
    return windyThreadPool;
  }
}
