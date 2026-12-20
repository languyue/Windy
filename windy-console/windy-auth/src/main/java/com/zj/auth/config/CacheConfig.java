package com.zj.auth.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.zj.auth.audit.AuditProperties;
import com.zj.auth.cache.CacheClient;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.cache.RedisCacheClient;
import com.zj.auth.cache.WindyCacheProperties;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;

/**
 * 缓存装配：本地单机默认使用内存实现，探测到 Redis 配置且连接可用时自动切换为 Redis 实现，
 * 使多实例部署下的会话、SSO 一次性票据、登录失败计数与权限缓存可以跨节点共享。
 *
 * @author guyuelan
 */
@Slf4j
@Configuration
@EnableConfigurationProperties({CacheProperties.class, WindyCacheProperties.class,
    SecurityProperties.class, AuditProperties.class})
public class CacheConfig {

    private static final String TYPE_MEMORY = "memory";

    private static final String TYPE_REDIS = "redis";

    private static final String[] REDIS_CONFIG_KEYS = {
        "spring.redis.host", "spring.redis.url", "spring.redis.cluster.nodes",
        "spring.redis.sentinel.nodes", "spring.redis.sentinel.master",
        "spring.data.redis.host", "spring.data.redis.url", "spring.data.redis.cluster.nodes",
        "spring.data.redis.sentinel.nodes", "spring.data.redis.sentinel.master"
    };

    @Bean
    @ConditionalOnMissingBean(CacheClient.class)
    public CacheClient cacheClient(WindyCacheProperties properties, Environment environment,
        ObjectProvider<StringRedisTemplate> redisTemplateProvider,
        ObjectProvider<ObjectMapper> objectMapperProvider) {
        String type = StringUtils.isBlank(properties.getType())
            ? "auto" : properties.getType().trim().toLowerCase(Locale.ROOT);
        if (TYPE_MEMORY.equals(type)) {
            log.info("windy cache backend: memory (forced by windy.cache.type)");
            return new MemoryCacheClient(properties.getMemoryMaxSize());
        }

        StringRedisTemplate redisTemplate = redisTemplateProvider.getIfAvailable();
        boolean redisConfigured = redisTemplate != null && isRedisConfigured(environment);
        if (TYPE_REDIS.equals(type)) {
            if (!redisConfigured) {
                throw new IllegalStateException(
                    "windy.cache.type=redis 但未配置 spring.redis 连接信息");
            }
            if (!pingRedis(redisTemplate, properties.getRedisProbeTimeoutMs())) {
                throw new IllegalStateException("windy.cache.type=redis 但 Redis 连接不可用");
            }
            log.info("windy cache backend: redis (keyPrefix={})", properties.getKeyPrefix());
            return new RedisCacheClient(redisTemplate, properties.getKeyPrefix(),
                objectMapper(objectMapperProvider));
        }

        if ("auto".equals(type) && redisConfigured) {
            if (pingRedis(redisTemplate, properties.getRedisProbeTimeoutMs())) {
                log.info("windy cache backend: redis (auto detected, keyPrefix={})",
                    properties.getKeyPrefix());
                return new RedisCacheClient(redisTemplate, properties.getKeyPrefix(),
                    objectMapper(objectMapperProvider));
            }
            log.warn("detected redis configuration but connection failed, "
                + "fallback to in-memory cache; multi-instance deployments require a reachable redis");
        }
        log.info("windy cache backend: memory (auto)");
        return new MemoryCacheClient(properties.getMemoryMaxSize());
    }

    private boolean isRedisConfigured(Environment environment) {
        for (String key : REDIS_CONFIG_KEYS) {
            if (StringUtils.isNotBlank(environment.getProperty(key))) {
                return true;
            }
        }
        return false;
    }

    private boolean pingRedis(StringRedisTemplate redisTemplate, long timeoutMs) {
        ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "windy-redis-probe");
            thread.setDaemon(true);
            return thread;
        });
        try {
            Future<Boolean> future = executor.submit(() -> {
                RedisConnection connection = redisTemplate.getConnectionFactory().getConnection();
                try {
                    return connection.ping() != null;
                } finally {
                    connection.close();
                }
            });
            return Boolean.TRUE.equals(future.get(Math.max(timeoutMs, 100L), TimeUnit.MILLISECONDS));
        } catch (Exception e) {
            log.warn("redis connectivity probe failed: {}", e.getMessage());
            return false;
        } finally {
            executor.shutdownNow();
        }
    }

    private ObjectMapper objectMapper(ObjectProvider<ObjectMapper> objectMapperProvider) {
        ObjectMapper objectMapper = objectMapperProvider.getIfAvailable();
        if (objectMapper != null) {
            return objectMapper;
        }
        return new ObjectMapper().configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);
    }
}
