package com.zj.auth.service;

import com.zj.auth.config.SecurityProperties;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.auth.UserPasswordHistoryBO;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * 密码策略：复杂度校验、历史密码防复用、有效期判断与历史记录维护。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PasswordPolicyService {

    /**
     * 常见弱口令黑名单（小写比对）
     */
    private static final Set<String> WEAK_PASSWORDS = Collections.unmodifiableSet(
        new HashSet<>(Arrays.asList(
            "12345678", "123456789", "1234567890", "87654321", "11111111", "88888888",
            "password", "password1", "passw0rd", "p@ssw0rd", "qwerty123", "qwertyuiop",
            "1qaz2wsx", "zaq12wsx", "admin123", "admin1234", "admin@123", "root1234",
            "a1234567", "abcd1234", "abc12345", "welcome1", "iloveyou")));

    private static final String BCRYPT_PREFIX_2A = "$2a$";

    private static final String BCRYPT_PREFIX_2B = "$2b$";

    private static final String BCRYPT_PREFIX_2Y = "$2y$";

    private static final long MILLIS_PER_DAY = 24L * 60 * 60 * 1000;

    private final PasswordEncoder passwordEncoder;

    private final IUserPasswordHistoryRepository passwordHistoryRepository;

    private final SecurityProperties securityProperties;

    private final BreachedPasswordChecker breachedPasswordChecker;

    public PasswordPolicyService(PasswordEncoder passwordEncoder,
        IUserPasswordHistoryRepository passwordHistoryRepository,
        SecurityProperties securityProperties) {
        this(passwordEncoder, passwordHistoryRepository, securityProperties,
            new BreachedPasswordChecker(securityProperties));
    }

    @Autowired
    public PasswordPolicyService(PasswordEncoder passwordEncoder,
        IUserPasswordHistoryRepository passwordHistoryRepository,
        SecurityProperties securityProperties,
        BreachedPasswordChecker breachedPasswordChecker) {
        this.passwordEncoder = passwordEncoder;
        this.passwordHistoryRepository = passwordHistoryRepository;
        this.securityProperties = securityProperties;
        this.breachedPasswordChecker = breachedPasswordChecker;
    }

    /**
     * 校验密码复杂度：长度、字符类别数量、是否包含用户名、弱口令黑名单
     */
    public void validateStrength(String userName, String rawPassword) {
        SecurityProperties.Password policy = securityProperties.getPassword();
        if (StringUtils.isBlank(rawPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        int length = rawPassword.length();
        if (length < policy.getMinLength() || length > policy.getMaxLength()) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        String lowerPassword = rawPassword.toLowerCase(Locale.ROOT);
        if (WEAK_PASSWORDS.contains(lowerPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        if (Objects.nonNull(breachedPasswordChecker)
            && breachedPasswordChecker.isBreached(rawPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_BREACHED);
        }
        if (StringUtils.isNotBlank(userName)) {
            String lowerUserName = userName.trim().toLowerCase(Locale.ROOT);
            if (lowerUserName.length() >= 3 && lowerPassword.contains(lowerUserName)) {
                throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
            }
        }
        if (countCharClasses(rawPassword) < policy.getRequireCharClasses()) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
    }

    /**
     * 校验新密码：复杂度 + 不得与当前密码相同 + 不得复用最近若干次历史密码
     */
    public void validateNewPassword(UserBO user, String rawPassword) {
        validateStrength(Objects.isNull(user) ? null : user.getUserName(), rawPassword);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        if (StringUtils.isNotBlank(user.getPassword())
            && passwordMatches(rawPassword, user.getPassword())) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        int historySize = securityProperties.getPassword().getHistorySize();
        if (historySize <= 0 || StringUtils.isBlank(user.getUserId())) {
            return;
        }
        List<UserPasswordHistoryBO> histories = passwordHistoryRepository.getRecentPasswords(
            user.getUserId(), historySize);
        if (Objects.isNull(histories)) {
            return;
        }
        for (UserPasswordHistoryBO history : histories) {
            if (Objects.nonNull(history) && StringUtils.isNotBlank(history.getPasswordHash())
                && passwordMatches(rawPassword, history.getPasswordHash())) {
                throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
            }
        }
    }

    /**
     * 记录一条历史密码摘要，并按保留条数裁剪；历史记录写入失败不阻断主流程
     */
    public void recordPassword(String userId, String encodedPassword) {
        if (StringUtils.isBlank(userId) || StringUtils.isBlank(encodedPassword)) {
            return;
        }
        try {
            UserPasswordHistoryBO history = new UserPasswordHistoryBO();
            history.setUserId(userId);
            history.setPasswordHash(encodedPassword);
            history.setCreateTime(System.currentTimeMillis());
            passwordHistoryRepository.createPasswordHistory(history);
            int historySize = securityProperties.getPassword().getHistorySize();
            if (historySize > 0) {
                passwordHistoryRepository.trimPasswords(userId, historySize);
            }
        } catch (Exception e) {
            log.warn("record password history failed, userId={}", userId, e);
        }
    }

    /**
     * 删除用户全部历史密码记录
     */
    public void clearHistory(String userId) {
        if (StringUtils.isBlank(userId)) {
            return;
        }
        try {
            passwordHistoryRepository.deleteByUserId(userId);
        } catch (Exception e) {
            log.warn("clear password history failed, userId={}", userId, e);
        }
    }

    /**
     * 判断密码是否已超过配置的有效期
     */
    public boolean isPasswordExpired(UserBO user) {
        int expireDays = securityProperties.getPassword().getExpireDays();
        if (expireDays <= 0 || Objects.isNull(user)) {
            return false;
        }
        Long passwordUpdateTime = user.getPasswordUpdateTime();
        if (Objects.isNull(passwordUpdateTime) || passwordUpdateTime <= 0) {
            return false;
        }
        long expireMillis = expireDays * MILLIS_PER_DAY;
        return System.currentTimeMillis() - passwordUpdateTime > expireMillis;
    }

    public boolean passwordMatches(String rawPassword, String storedPassword) {
        if (StringUtils.isBlank(rawPassword) || StringUtils.isBlank(storedPassword)) {
            return false;
        }
        if (isBcrypt(storedPassword)) {
            return passwordEncoder.matches(rawPassword, storedPassword);
        }
        return Objects.equals(rawPassword, storedPassword);
    }

    private int countCharClasses(String value) {
        boolean upper = false;
        boolean lower = false;
        boolean digit = false;
        boolean special = false;
        for (char c : value.toCharArray()) {
            if (Character.isUpperCase(c)) {
                upper = true;
            } else if (Character.isLowerCase(c)) {
                lower = true;
            } else if (Character.isDigit(c)) {
                digit = true;
            } else {
                special = true;
            }
        }
        int classes = 0;
        if (upper) {
            classes++;
        }
        if (lower) {
            classes++;
        }
        if (digit) {
            classes++;
        }
        if (special) {
            classes++;
        }
        return classes;
    }

    private boolean isBcrypt(String password) {
        return password.startsWith(BCRYPT_PREFIX_2A) || password.startsWith(BCRYPT_PREFIX_2B)
            || password.startsWith(BCRYPT_PREFIX_2Y);
    }
}
