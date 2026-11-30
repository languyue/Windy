package com.zj.feature.config;

import com.zj.common.adapter.pool.WindyThreadPool;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 插件变更通知的执行池。
 *
 * <p>启用/删除插件是低频操作，通知 master 只是让它立刻刷新可用插件列表，
 * 真正的兜底是 client 的 5 秒轮询。所以池不需要大：单线程排队足够，
 * 队列满时明确拒绝并记录日志，不能让它堆积成内存增长点，也不能占用 commonPool。</p>
 *
 * @author guyuelan
 */
@Configuration
public class PluginNotifyConfig {

  @Bean("pluginNotifyPool")
  public Executor getPluginNotifyPool() {
    WindyThreadPool windyThreadPool = new WindyThreadPool();
    windyThreadPool.setCorePoolSize(1);
    windyThreadPool.setMaxPoolSize(2);
    windyThreadPool.setAllowCoreThreadTimeOut(true);
    windyThreadPool.setQueueSize(10);
    windyThreadPool.setThreadNamePrefix("plugin-notify-");
    windyThreadPool.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
    return windyThreadPool;
  }
}
