package com.zj.auth.cache;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 缓存中间件自动探测配置。
 *
 * @author guyuelan
 */
@Data
@ConfigurationProperties(prefix = "windy.cache")
public class WindyCacheProperties {

    /**
     * 缓存类型：auto 自动探测（配置并连通 Redis 时使用 Redis，否则使用内存），
     * memory 强制内存，redis 强制 Redis（不可用时启动失败）
     */
    private String type = "auto";

    /**
     * Redis key 统一前缀，避免与其他应用共享实例时冲突
     */
    private String keyPrefix = "windy:";

    /**
     * 内存缓存最大条目数
     */
    private int memoryMaxSize = 100000;

    /**
     * Redis 连通性探测超时时间（毫秒）
     */
    private long redisProbeTimeoutMs = 1500;
}
