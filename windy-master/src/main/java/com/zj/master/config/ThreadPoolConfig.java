package com.zj.master.config;

import com.zj.common.adapter.monitor.collector.PoolMetricsCollector;
import com.zj.common.adapter.pool.WindyThreadPool;
import java.util.List;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * @author guyuelan
 * @since 2023/4/14
 */
@Slf4j
@Configuration
public class ThreadPoolConfig {

  @Bean("pipelineExecutorPool")
  public WindyThreadPool getPipelineExecutor() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(20);
    windyThreadPool.setMaxPoolSize(40);
    windyThreadPool.setTimeout(3600 * 3L);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("master-pipeline-");
    return windyThreadPool;
  }

  @Bean("featureExecutorPool")
  public WindyThreadPool getFeatureExecutor() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(20);
    windyThreadPool.setMaxPoolSize(40);
    windyThreadPool.setTimeout(3600 * 3L);
    windyThreadPool.setAllowCoreThreadTimeOut(false);
    windyThreadPool.setQueueSize(100);
    windyThreadPool.setThreadNamePrefix("master-feature-");
    return windyThreadPool;
  }

  /**
   * 池指标采集器：显式声明而不是靠 @Component。console 也扫 com.zj.common，
   * 自动装配会让它拿到一个空采集器并白跑 30 秒一次的采样
   */
  @Bean
  public PoolMetricsCollector poolMetricsCollector(List<WindyThreadPool> threadPools) {
    return new PoolMetricsCollector(threadPools);
  }
}
