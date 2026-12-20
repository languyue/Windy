package com.zj.auth.cache;

import com.fasterxml.jackson.core.type.TypeReference;
import java.util.Set;

/**
 * 缓存客户端抽象。
 *
 * <p>本地单机默认使用内存实现；检测到 Redis 配置且连通时自动切换为 Redis 实现，
 * 使多实例部署下的登录会话、SSO 一次性票据、登录失败计数与权限缓存可以跨节点共享。</p>
 *
 * @author guyuelan
 */
public interface CacheClient {

    /**
     * 写入缓存
     * @param key 缓存键
     * @param value 缓存值
     * @param ttlSeconds 过期时间（秒），小于等于 0 表示不过期
     */
    void set(String key, Object value, long ttlSeconds);

    /**
     * 读取缓存并转换为指定类型
     */
    <T> T get(String key, Class<T> type);

    /**
     * 读取缓存并转换为泛型类型
     */
    <T> T get(String key, TypeReference<T> typeReference);

    /**
     * 原子读取并删除缓存，用于一次性票据消费
     */
    <T> T getAndDelete(String key, Class<T> type);

    /**
     * 删除缓存
     */
    boolean delete(String key);

    /**
     * 判断键是否存在
     */
    boolean exists(String key);

    /**
     * 原子递增计数，返回递增后的值
     */
    long increment(String key, long delta);

    /**
     * 刷新键的过期时间（秒）
     */
    void expire(String key, long ttlSeconds);

    /**
     * 向集合追加元素
     */
    void addToSet(String key, String value);

    /**
     * 从集合移除元素
     */
    void removeFromSet(String key, String value);

    /**
     * 获取集合全部元素
     */
    Set<String> members(String key);

    /**
     * 当前使用的缓存后端：memory / redis
     */
    String backend();
}
