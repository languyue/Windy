package com.zj.auth.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import lombok.extern.slf4j.Slf4j;

/**
 * 进程内缓存实现，单机默认后端。
 *
 * <p>按条目记录绝对过期时间，写入时惰性清理过期条目并在超出容量上限时淘汰最旧条目，
 * 不引入额外中间件依赖。</p>
 *
 * @author guyuelan
 */
@Slf4j
public class MemoryCacheClient implements CacheClient {

    private static final int CLEANUP_INTERVAL = 256;

    private final int maxSize;

    private final ConcurrentHashMap<String, CacheEntry> store = new ConcurrentHashMap<>();

    private final AtomicLong writeCounter = new AtomicLong();

    public MemoryCacheClient(int maxSize) {
        this.maxSize = Math.max(maxSize, 100);
    }

    @Override
    public void set(String key, Object value, long ttlSeconds) {
        if (value == null) {
            return;
        }
        store.put(key, new CacheEntry(value, expireAt(ttlSeconds)));
        afterWrite();
    }

    @Override
    public <T> T get(String key, Class<T> type) {
        Object value = getRaw(key);
        return castValue(value, type);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(String key, TypeReference<T> typeReference) {
        Object value = getRaw(key);
        if (value == null) {
            return null;
        }
        Type type = typeReference.getType();
        if (type instanceof Class) {
            return (T) castValue(value, (Class<?>) type);
        }
        if (type instanceof ParameterizedType) {
            Type rawType = ((ParameterizedType) type).getRawType();
            if (rawType instanceof Class && ((Class<?>) rawType).isInstance(value)) {
                return (T) value;
            }
        }
        return (T) value;
    }

    @Override
    public <T> T getAndDelete(String key, Class<T> type) {
        CacheEntry entry = store.remove(key);
        if (entry == null || isExpired(entry, System.currentTimeMillis())) {
            return null;
        }
        return castValue(entry.value, type);
    }

    @Override
    public boolean delete(String key) {
        return store.remove(key) != null;
    }

    @Override
    public boolean exists(String key) {
        CacheEntry entry = store.get(key);
        return entry != null && !isExpired(entry, System.currentTimeMillis());
    }

    @Override
    public synchronized long increment(String key, long delta) {
        long now = System.currentTimeMillis();
        CacheEntry existing = store.get(key);
        long current = 0L;
        long expireAt = 0L;
        if (existing != null && !isExpired(existing, now)) {
            if (existing.value instanceof Number) {
                current = ((Number) existing.value).longValue();
            }
            expireAt = existing.expireAt;
        }
        long next = current + delta;
        store.put(key, new CacheEntry(next, expireAt));
        afterWrite();
        return next;
    }

    @Override
    public synchronized void expire(String key, long ttlSeconds) {
        CacheEntry existing = store.get(key);
        if (existing == null || isExpired(existing, System.currentTimeMillis())) {
            return;
        }
        store.put(key, new CacheEntry(existing.value, expireAt(ttlSeconds)));
    }

    @Override
    public synchronized void addToSet(String key, String value) {
        if (value == null) {
            return;
        }
        long now = System.currentTimeMillis();
        CacheEntry existing = store.get(key);
        long expireAt = 0L;
        Set<String> set = new LinkedHashSet<>();
        if (existing != null && !isExpired(existing, now)) {
            expireAt = existing.expireAt;
            if (existing.value instanceof Set) {
                for (Object item : (Set<?>) existing.value) {
                    if (item != null) {
                        set.add(String.valueOf(item));
                    }
                }
            }
        }
        set.add(value);
        store.put(key, new CacheEntry(set, expireAt));
        afterWrite();
    }

    @Override
    public synchronized void removeFromSet(String key, String value) {
        CacheEntry existing = store.get(key);
        if (existing == null || isExpired(existing, System.currentTimeMillis())
            || !(existing.value instanceof Set)) {
            return;
        }
        Set<String> set = copySet((Set<?>) existing.value);
        if (!set.remove(value)) {
            return;
        }
        if (set.isEmpty()) {
            store.remove(key);
        } else {
            store.put(key, new CacheEntry(set, existing.expireAt));
        }
    }

    @Override
    public Set<String> members(String key) {
        CacheEntry existing = store.get(key);
        if (existing == null || isExpired(existing, System.currentTimeMillis())
            || !(existing.value instanceof Set)) {
            return Collections.emptySet();
        }
        return copySet((Set<?>) existing.value);
    }

    @Override
    public String backend() {
        return "memory";
    }

    private Object getRaw(String key) {
        CacheEntry entry = store.get(key);
        if (entry == null) {
            return null;
        }
        if (isExpired(entry, System.currentTimeMillis())) {
            store.remove(key, entry);
            return null;
        }
        return entry.value;
    }

    @SuppressWarnings("unchecked")
    private <T> T castValue(Object value, Class<T> type) {
        if (value == null) {
            return null;
        }
        if (type == null || type.isInstance(value)) {
            return (T) value;
        }
        if (value instanceof Number) {
            Number number = (Number) value;
            if (type == Long.class) {
                return (T) Long.valueOf(number.longValue());
            }
            if (type == Integer.class) {
                return (T) Integer.valueOf(number.intValue());
            }
            if (type == String.class) {
                return (T) String.valueOf(number.longValue());
            }
        }
        if (type == String.class) {
            return (T) String.valueOf(value);
        }
        return null;
    }

    private Set<String> copySet(Set<?> source) {
        Set<String> copy = new LinkedHashSet<>();
        for (Object item : source) {
            if (item != null) {
                copy.add(String.valueOf(item));
            }
        }
        return copy;
    }

    private long expireAt(long ttlSeconds) {
        return ttlSeconds > 0 ? System.currentTimeMillis() + ttlSeconds * 1000L : 0L;
    }

    private boolean isExpired(CacheEntry entry, long now) {
        return entry.expireAt > 0 && now >= entry.expireAt;
    }

    private void afterWrite() {
        if (writeCounter.incrementAndGet() % CLEANUP_INTERVAL == 0 || store.size() > maxSize) {
            cleanup();
        }
    }

    private void cleanup() {
        long now = System.currentTimeMillis();
        store.entrySet().removeIf(entry -> isExpired(entry.getValue(), now));
        if (store.size() <= maxSize) {
            return;
        }
        Iterator<Map.Entry<String, CacheEntry>> iterator = store.entrySet().iterator();
        while (iterator.hasNext() && store.size() > maxSize) {
            iterator.next();
            iterator.remove();
        }
    }

    private static final class CacheEntry {

        private final Object value;

        private final long expireAt;

        private CacheEntry(Object value, long expireAt) {
            this.value = value;
            this.expireAt = expireAt;
        }
    }
}
