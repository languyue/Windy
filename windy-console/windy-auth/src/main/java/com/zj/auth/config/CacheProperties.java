package com.zj.auth.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Web 会话 token 配置。
 *
 * @author guyuelan
 */
@ConfigurationProperties(prefix = "windy.token")
public class CacheProperties {

    private static final int DEFAULT_EXPIRE_SECONDS = 86400;

    private static final int DEFAULT_REMEMBER_EXPIRE_SECONDS = 2592000;

    private static final int DEFAULT_ACCESS_EXPIRE_SECONDS = 1800;

    private static final int DEFAULT_IDLE_SECONDS = 7200;

    /**
     * 普通登录会话有效期（秒），默认 1 天
     */
    private Integer expire;

    /**
     * 勾选记住我时的会话有效期（秒），默认 30 天
     */
    private Integer rememberExpire;

    /**
     * 访问令牌（JWT）有效期（秒），默认 30 分钟，小于等于 0 表示与登录会话等长
     */
    private Integer accessExpire;

    /**
     * 会话空闲超时（秒），默认 2 小时，小于等于 0 表示关闭空闲超时
     */
    private Integer idle;

    public Integer getExpire() {
        return expire;
    }

    public void setExpire(Integer expire) {
        this.expire = expire;
    }

    public Integer getRememberExpire() {
        return rememberExpire;
    }

    public void setRememberExpire(Integer rememberExpire) {
        this.rememberExpire = rememberExpire;
    }

    public Integer getAccessExpire() {
        return accessExpire;
    }

    public void setAccessExpire(Integer accessExpire) {
        this.accessExpire = accessExpire;
    }

    public Integer getIdle() {
        return idle;
    }

    public void setIdle(Integer idle) {
        this.idle = idle;
    }

    public int getExpireSeconds() {
        return expire == null || expire <= 0 ? DEFAULT_EXPIRE_SECONDS : expire;
    }

    public int getRememberExpireSeconds() {
        return rememberExpire == null || rememberExpire <= 0
            ? DEFAULT_REMEMBER_EXPIRE_SECONDS : rememberExpire;
    }

    /**
     * 访问令牌有效期（秒），未配置时取 30 分钟与会话有效期的较小值；配置小于等于 0 时跟随会话有效期
     */
    public int getAccessExpireSeconds() {
        int sessionSeconds = getExpireSeconds();
        if (accessExpire == null) {
            return Math.min(DEFAULT_ACCESS_EXPIRE_SECONDS, sessionSeconds);
        }
        if (accessExpire <= 0) {
            return sessionSeconds;
        }
        return accessExpire;
    }

    /**
     * 空闲超时（秒），未配置时默认 2 小时，小于等于 0 表示关闭空闲超时
     */
    public int getIdleSeconds() {
        return idle == null ? DEFAULT_IDLE_SECONDS : idle;
    }

    /**
     * 空闲超时（毫秒），小于等于 0 表示关闭空闲超时
     */
    public long getIdleExpireMillis() {
        int seconds = getIdleSeconds();
        return seconds > 0 ? seconds * 1000L : 0L;
    }
}
