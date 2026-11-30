package com.zj.metrics.schedule;

import com.zj.common.adapter.pool.WindyThreadPool;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;

@Configuration
public class PoolConfiguration {

    @Bean("metricParserPool")
    public Executor getMetricParserPool() {
        WindyThreadPool windyThreadPool = new WindyThreadPool();
        //队列必须远小于待处理定义数，否则任务永远先入队，maxPoolSize 形同虚设
        windyThreadPool.setCorePoolSize(4);
        windyThreadPool.setMaxPoolSize(16);
        windyThreadPool.setAllowCoreThreadTimeOut(true);
        windyThreadPool.setQueueSize(20);
        windyThreadPool.setThreadNamePrefix("metric-");
        windyThreadPool.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        return windyThreadPool;
    }
}
