package com.zj.auth.provider;

import com.zj.auth.service.LoginAttemptService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IUserCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

/**
 * 本地用户名密码认证。
 *
 * <p>存量密码可能是明文，首次校验成功后自动升级为 BCrypt 并标记需要重置密码；
 * 已是 BCrypt 的密码直接校验摘要。认证过程内置登录失败计数与账号锁定，
 * 用户不存在时仍执行一次 BCrypt 校验以平衡响应耗时，避免通过时间差枚举用户。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class LocalPasswordIdentityProvider implements IdentityProvider {

    private static final String BCRYPT_PREFIX_2A = "$2a$";

    private static final String BCRYPT_PREFIX_2B = "$2b$";

    private static final String BCRYPT_PREFIX_2Y = "$2y$";

    /**
     * 固定 BCrypt 摘要，用户不存在或锁定时用于消耗与真实校验一致的 CPU 时间
     */
    private static final String DUMMY_BCRYPT_HASH =
        "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final IUserQueryRepository userQueryRepository;

    private final IUserCommandRepository userCommandRepository;

    private final PasswordEncoder passwordEncoder;

    private final LoginAttemptService loginAttemptService;

    public LocalPasswordIdentityProvider(IUserQueryRepository userQueryRepository,
        IUserCommandRepository userCommandRepository, PasswordEncoder passwordEncoder,
        LoginAttemptService loginAttemptService) {
        this.userQueryRepository = userQueryRepository;
        this.userCommandRepository = userCommandRepository;
        this.passwordEncoder = passwordEncoder;
        this.loginAttemptService = loginAttemptService;
    }

    @Override
    public LoginType type() {
        return LoginType.LOCAL;
    }

    @Override
    public UserBO authenticate(LoginRequest request) {
        String userName = request.getUserName();
        String rawPassword = request.getPassword();
        if (StringUtils.isBlank(userName) || StringUtils.isBlank(rawPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }

        if (loginAttemptService.isLocked(userName)) {
            dummyPasswordCheck(rawPassword);
            log.info("account is locked, userName={}", userName);
            throw new ApiException(ErrorCode.USER_ACCOUNT_LOCKED);
        }

        UserBO user = userQueryRepository.getUserByUserName(userName);
        if (Objects.isNull(user)) {
            dummyPasswordCheck(rawPassword);
            loginAttemptService.registerFailure(userName);
            log.info("user not find, userName={}", userName);
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        if (Objects.equals(UserStatus.DISABLE.getType(), user.getStatus())) {
            log.info("user was blocked, userName={}", userName);
            throw new ApiException(ErrorCode.USER_WAS_BLOCKED);
        }

        String storedPassword = user.getPassword();
        if (isBcrypt(storedPassword)) {
            if (!passwordEncoder.matches(rawPassword, storedPassword)) {
                throwPasswordError(userName);
            }
            loginAttemptService.reset(userName);
            return user;
        }

        if (!Objects.equals(rawPassword, storedPassword)) {
            throwPasswordError(userName);
        }
        loginAttemptService.reset(userName);
        upgradeLegacyPassword(user, rawPassword);
        return user;
    }

    private void dummyPasswordCheck(String rawPassword) {
        try {
            passwordEncoder.matches(rawPassword, DUMMY_BCRYPT_HASH);
        } catch (Exception e) {
            log.debug("dummy password check error: {}", e.getMessage());
        }
    }

    private void throwPasswordError(String userName) {
        boolean locked = loginAttemptService.registerFailure(userName);
        if (locked) {
            throw new ApiException(ErrorCode.USER_ACCOUNT_LOCKED);
        }
        throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
    }

    private boolean isBcrypt(String password) {
        return StringUtils.isNotBlank(password) && (password.startsWith(BCRYPT_PREFIX_2A)
            || password.startsWith(BCRYPT_PREFIX_2B) || password.startsWith(BCRYPT_PREFIX_2Y));
    }

    private void upgradeLegacyPassword(UserBO user, String rawPassword) {
        user.setPassword(passwordEncoder.encode(rawPassword));
        user.setSalt(null);
        user.setPasswordResetRequired(1);
        userCommandRepository.updateUser(user);
        log.info("legacy plain password is upgraded to bcrypt, userId={}", user.getUserId());
    }
}
