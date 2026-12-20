package com.zj.auth.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * Redis 缓存实现，多实例部署时通过 Redis 共享会话与计数。
 *
 * @author guyuelan
 */
@Slf4j
public class RedisCacheClient implements CacheClient {

    private final StringRedisTemplate redisTemplate;

    private final String keyPrefix;

    private final ObjectMapper objectMapper;

    /**
     * 原子消费脚本：读取并删除，避免并发下同一一次性凭证被消费两次
     */
    private static final DefaultRedisScript<String> GET_AND_DELETE_SCRIPT;

    static {
        GET_AND_DELETE_SCRIPT = new DefaultRedisScript<>();
        GET_AND_DELETE_SCRIPT.setScriptText(
            "local v = redis.call('GET', KEYS[1]); if v then redis.call('DEL', KEYS[1]); end; return v;");
        GET_AND_DELETE_SCRIPT.setResultType(String.class);
    }

    public RedisCacheClient(StringRedisTemplate redisTemplate, String keyPrefix,
        ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.keyPrefix = StringUtils.isBlank(keyPrefix) ? "" : keyPrefix;
        this.objectMapper = objectMapper;
    }

    @Override
    public void set(String key, Object value, long ttlSeconds) {
        String json = serialize(value);
        if (ttlSeconds > 0) {
            redisTemplate.opsForValue().set(fullKey(key), json, ttlSeconds, TimeUnit.SECONDS);
        } else {
            redisTemplate.opsForValue().set(fullKey(key), json);
        }
    }

    @Override
    public <T> T get(String key, Class<T> type) {
        String json = redisTemplate.opsForValue().get(fullKey(key));
        return deserialize(json, type);
    }

    @Override
    public <T> T get(String key, TypeReference<T> typeReference) {
        String json = redisTemplate.opsForValue().get(fullKey(key));
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, typeReference);
        } catch (Exception e) {
            log.error("deserialize redis cache value failed, key={}", key, e);
            throw new IllegalStateException("反序列化缓存内容失败: " + key, e);
        }
    }

    @Override
    public <T> T getAndDelete(String key, Class<T> type) {
        String json = redisTemplate.execute(GET_AND_DELETE_SCRIPT,
            Collections.singletonList(fullKey(key)));
        return deserialize(json, type);
    }

    @Override
    public boolean delete(String key) {
        return Boolean.TRUE.equals(redisTemplate.delete(fullKey(key)));
    }

    @Override
    public boolean exists(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(fullKey(key)));
    }

    @Override
    public long increment(String key, long delta) {
        Long value = redisTemplate.opsForValue().increment(fullKey(key), delta);
        return value == null ? 0L : value;
    }

    @Override
    public void expire(String key, long ttlSeconds) {
        if (ttlSeconds > 0) {
            redisTemplate.expire(fullKey(key), ttlSeconds, TimeUnit.SECONDS);
        }
    }

    @Override
    public void addToSet(String key, String value) {
        redisTemplate.opsForSet().add(fullKey(key), value);
    }

    @Override
    public void removeFromSet(String key, String value) {
        redisTemplate.opsForSet().remove(fullKey(key), value);
    }

    @Override
    public Set<String> members(String key) {
        Set<String> members = redisTemplate.opsForSet().members(fullKey(key));
        return members == null ? Collections.emptySet() : members;
    }

    @Override
    public String backend() {
        return "redis";
    }

    private String fullKey(String key) {
        return keyPrefix + key;
    }

    private String serialize(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            log.error("serialize value for redis failed", e);
            throw new IllegalStateException("序列化缓存内容失败", e);
        }
    }

    private <T> T deserialize(String json, Class<T> type) {
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (Exception e) {
            log.error("deserialize redis cache value failed, type={}", type.getName(), e);
            throw new IllegalStateException("反序列化缓存内容失败", e);
        }
    }
}
