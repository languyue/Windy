package com.zj.auth.service;

import com.zj.auth.cache.CacheClient;
import com.zj.auth.config.SecurityProperties;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * 登录失败计数与账号锁定。
 *
 * <p>失败次数按用户名计数并放在缓存中，多实例部署时随缓存中间件共享；
 * 达到阈值后写入锁定标记，锁定期内即使密码正确也拒绝登录。锁定截止时间会同步落库，
 * 缓存未命中或重启后仍可从用户表恢复锁定状态，保证锁定状态不只依赖缓存。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class LoginAttemptService {

    private static final String FAIL_KEY_PREFIX = "login:fail:";

    private static final String LOCK_KEY_PREFIX = "login:lock:";

    private static final long MILLIS_PER_SECOND = 1000L;

    private static final long MILLIS_PER_MINUTE = 60 * 1000L;

    private final CacheClient cacheClient;

    private final SecurityProperties securityProperties;

    private final IUserCommandRepository userRepository;

    public LoginAttemptService(CacheClient cacheClient, SecurityProperties securityProperties) {
        this(cacheClient, securityProperties, null);
    }

    @Autowired
    public LoginAttemptService(CacheClient cacheClient, SecurityProperties securityProperties,
        IUserCommandRepository userRepository) {
        this.cacheClient = cacheClient;
        this.securityProperties = securityProperties;
        this.userRepository = userRepository;
    }

    /**
     * 账号当前是否处于锁定期
     */
    public boolean isLocked(String userName) {
        return Objects.nonNull(getLockUntilMillis(userName));
    }

    /**
     * 距离解锁还剩多少秒，未锁定时返回 0
     */
    public long getLockRemainingSeconds(String userName) {
        Long lockUntil = getLockUntilMillis(userName);
        if (Objects.isNull(lockUntil)) {
            return 0L;
        }
        long remainingMillis = lockUntil - System.currentTimeMillis();
        if (remainingMillis <= 0) {
            return 0L;
        }
        return (remainingMillis + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND;
    }

    /**
     * 获取锁定的截止时间戳（毫秒），未锁定时返回 null。
     *
     * <p>优先读取缓存，缓存未命中或已过期时回查用户表的 lock_until 字段兜底，
     * 库中仍在锁定期时回填缓存继续生效。</p>
     */
    public Long getLockUntilMillis(String userName) {
        String lockKey = lockKey(userName);
        if (Objects.isNull(lockKey)) {
            return null;
        }
        long now = System.currentTimeMillis();
        Long lockUntil = cacheClient.get(lockKey, Long.class);
        if (Objects.nonNull(lockUntil)) {
            if (now < lockUntil) {
                return lockUntil;
            }
            cacheClient.delete(lockKey);
            clearLockInDatabase(userName);
            return null;
        }
        return loadLockFromDatabase(userName, lockKey, now);
    }

    /**
     * 记录一次登录失败，达到阈值时写入锁定标记并返回 true
     */
    public boolean registerFailure(String userName) {
        String failKey = failKey(userName);
        if (Objects.isNull(failKey)) {
            return false;
        }
        SecurityProperties.Login login = securityProperties.getLogin();
        long failures = cacheClient.increment(failKey, 1);
        if (failures == 1) {
            cacheClient.expire(failKey, Math.max(login.getFailureWindowSeconds(), 1));
        }
        if (failures >= Math.max(login.getMaxFailures(), 1)) {
            long lockMillis = Math.max(login.getLockMinutes(), 1) * MILLIS_PER_MINUTE;
            long lockUntil = System.currentTimeMillis() + lockMillis;
            cacheClient.set(lockKey(userName), lockUntil,
                Math.max(lockMillis / MILLIS_PER_SECOND, 1));
            cacheClient.delete(failKey);
            syncLockToDatabase(userName, lockUntil);
            log.info("login failures reached threshold, account is locked for {} minutes",
                login.getLockMinutes());
            return true;
        }
        return false;
    }

    /**
     * 登录成功后清空失败计数与锁定标记
     */
    public void reset(String userName) {
        String failKey = failKey(userName);
        if (Objects.nonNull(failKey)) {
            cacheClient.delete(failKey);
        }
        String lockKey = lockKey(userName);
        if (Objects.nonNull(lockKey)) {
            boolean hadLock = Objects.nonNull(cacheClient.get(lockKey, Long.class));
            cacheClient.delete(lockKey);
            if (hadLock) {
                clearLockInDatabase(userName);
            }
        }
    }

    /**
     * 管理员解锁：清空锁定标记与失败计数，并同步清除库中的锁定状态
     */
    public void unlock(String userName) {
        reset(userName);
        clearLockInDatabase(userName);
    }

    private Long loadLockFromDatabase(String userName, String lockKey, long now) {
        if (Objects.isNull(userRepository) || StringUtils.isBlank(userName)) {
            return null;
        }
        try {
            UserBO user = userRepository.getUserByUserName(normalize(userName));
            if (Objects.isNull(user) || Objects.isNull(user.getLockUntil())) {
                return null;
            }
            if (now < user.getLockUntil()) {
                long remainingSeconds = Math.max((user.getLockUntil() - now) / MILLIS_PER_SECOND, 1);
                cacheClient.set(lockKey, user.getLockUntil(), remainingSeconds);
                return user.getLockUntil();
            }
            userRepository.updateLockUntil(user.getUserId(), null);
        } catch (Exception e) {
            log.warn("load lock state from database failed, userName={}", userName, e);
        }
        return null;
    }

    private void syncLockToDatabase(String userName, long lockUntil) {
        if (Objects.isNull(userRepository)) {
            return;
        }
        try {
            UserBO user = userRepository.getUserByUserName(normalize(userName));
            if (Objects.nonNull(user) && StringUtils.isNotBlank(user.getUserId())) {
                userRepository.updateLockUntil(user.getUserId(), lockUntil);
            }
        } catch (Exception e) {
            log.warn("sync lock state to database failed, userName={}", userName, e);
        }
    }

    private void clearLockInDatabase(String userName) {
        if (Objects.isNull(userRepository)) {
            return;
        }
        try {
            UserBO user = userRepository.getUserByUserName(normalize(userName));
            if (Objects.nonNull(user) && Objects.nonNull(user.getLockUntil())) {
                userRepository.updateLockUntil(user.getUserId(), null);
            }
        } catch (Exception e) {
            log.warn("clear lock state in database failed, userName={}", userName, e);
        }
    }

    private String normalize(String userName) {
        return StringUtils.isBlank(userName) ? null : userName.trim();
    }

    private String failKey(String userName) {
        String name = normalize(userName);
        return Objects.isNull(name) ? null : FAIL_KEY_PREFIX + name;
    }

    private String lockKey(String userName) {
        String name = normalize(userName);
        return Objects.isNull(name) ? null : LOCK_KEY_PREFIX + name;
    }
}
