package com.zj.auth.provider;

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
 * 已是 BCrypt 的密码直接校验摘要。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class LocalPasswordIdentityProvider implements IdentityProvider {

    private static final String BCRYPT_PREFIX_2A = "$2a$";

    private static final String BCRYPT_PREFIX_2B = "$2b$";

    private static final String BCRYPT_PREFIX_2Y = "$2y$";

    private final IUserQueryRepository userQueryRepository;

    private final IUserCommandRepository userCommandRepository;

    private final PasswordEncoder passwordEncoder;

    public LocalPasswordIdentityProvider(IUserQueryRepository userQueryRepository,
        IUserCommandRepository userCommandRepository, PasswordEncoder passwordEncoder) {
        this.userQueryRepository = userQueryRepository;
        this.userCommandRepository = userCommandRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    public LoginType type() {
        return LoginType.LOCAL;
    }

    @Override
    public UserBO authenticate(LoginRequest request) {
        if (StringUtils.isBlank(request.getUserName())) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        UserBO user = userQueryRepository.getUserByUserName(request.getUserName());
        if (Objects.isNull(user)) {
            log.info("user not find, userName={}", request.getUserName());
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        if (Objects.equals(UserStatus.DISABLE.getType(), user.getStatus())) {
            log.info("user was blocked, userName={}", request.getUserName());
            throw new ApiException(ErrorCode.USER_WAS_BLOCKED);
        }

        String rawPassword = request.getPassword();
        if (StringUtils.isBlank(rawPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        String storedPassword = user.getPassword();
        if (isBcrypt(storedPassword)) {
            if (!passwordEncoder.matches(rawPassword, storedPassword)) {
                throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
            }
            return user;
        }

        if (!Objects.equals(rawPassword, storedPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        upgradeLegacyPassword(user, rawPassword);
        return user;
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
