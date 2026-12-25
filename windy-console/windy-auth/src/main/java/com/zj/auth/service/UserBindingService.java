package com.zj.auth.service;

import com.zj.auth.config.SsoProviderConfig;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.GroupBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.auth.UserIdentityBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IGroupQueryRepository;
import com.zj.domain.repository.auth.IUserCommandRepository;
import com.zj.domain.repository.auth.IUserIdentityCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

/**
 * SSO 外部身份与平台用户的绑定与自动开户。
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class UserBindingService {

    private static final String BINDING_MODE_AUTO_BY_USERNAME = "AUTO_BY_USERNAME";

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private final IUserIdentityCommandRepository identityRepository;

    private final IUserQueryRepository userQueryRepository;

    private final IUserCommandRepository userCommandRepository;

    private final IGroupQueryRepository groupQueryRepository;

    private final UniqueIdService uniqueIdService;

    private final PasswordEncoder passwordEncoder;

    public UserBindingService(IUserIdentityCommandRepository identityRepository,
        IUserQueryRepository userQueryRepository, IUserCommandRepository userCommandRepository,
        IGroupQueryRepository groupQueryRepository, UniqueIdService uniqueIdService,
        PasswordEncoder passwordEncoder) {
        this.identityRepository = identityRepository;
        this.userQueryRepository = userQueryRepository;
        this.userCommandRepository = userCommandRepository;
        this.groupQueryRepository = groupQueryRepository;
        this.uniqueIdService = uniqueIdService;
        this.passwordEncoder = passwordEncoder;
    }

    /**
     * 根据外部身份解析平台用户，必要时按配置自动绑定或开户。
     */
    public UserBO resolveUser(SsoProviderConfig provider, String externalId, String userName,
        String displayName) {
        UserIdentityBO identity = identityRepository.getIdentity(provider.getProviderId(), externalId);
        if (Objects.nonNull(identity)) {
            UserBO user = userQueryRepository.getUserByUserId(identity.getUserId());
            if (Objects.isNull(user)) {
                log.info("identity is bound to a missing user, provider={} externalId={}",
                    provider.getProviderId(), externalId);
                throw new ApiException(ErrorCode.SSO_USER_NOT_BOUND);
            }
            clearPasswordResetRequired(user);
            return user;
        }

        UserBO existingUser = StringUtils.isBlank(userName) ? null
            : userQueryRepository.getUserByUserName(userName);
        if (Objects.nonNull(existingUser)) {
            if (provider.isAutoCreateUser() || BINDING_MODE_AUTO_BY_USERNAME.equalsIgnoreCase(
                provider.getBindingMode())) {
                bindIdentity(provider, existingUser.getUserId(), externalId, displayName);
                clearPasswordResetRequired(existingUser);
                return existingUser;
            }
            log.info("sso user is not bound and binding mode is manual, provider={} userName={}",
                provider.getProviderId(), userName);
            throw new ApiException(ErrorCode.SSO_USER_NOT_BOUND);
        }

        if (!provider.isAutoCreateUser()) {
            log.info("sso user not find and auto create is disabled, provider={} userName={}",
                provider.getProviderId(), userName);
            throw new ApiException(ErrorCode.SSO_USER_NOT_BOUND);
        }
        return autoCreateUser(provider, externalId, userName, displayName);
    }

    private UserBO autoCreateUser(SsoProviderConfig provider, String externalId, String userName,
        String displayName) {
        UserBO user = new UserBO();
        user.setUserId(uniqueIdService.getUniqueId());
        user.setUserName(resolveUniqueUserName(userName, externalId));
        user.setNickName(StringUtils.isBlank(displayName) ? user.getUserName() : displayName);
        user.setGroupId(resolveGroupId(provider));
        user.setPassword(passwordEncoder.encode(generateRandomPassword()));
        user.setStatus(UserStatus.NORMAL.getType());
        user.setPasswordResetRequired(0);
        user.setCreateTime(System.currentTimeMillis());
        user.setUpdateTime(System.currentTimeMillis());
        userCommandRepository.createUser(user);
        bindIdentity(provider, user.getUserId(), externalId, displayName);
        log.info("sso user is auto created, provider={} userId={} userName={}",
            provider.getProviderId(), user.getUserId(), user.getUserName());
        return user;
    }

    private void bindIdentity(SsoProviderConfig provider, String userId, String externalId,
        String displayName) {
        UserIdentityBO identityBO = new UserIdentityBO();
        identityBO.setUserId(userId);
        identityBO.setProviderId(provider.getProviderId());
        identityBO.setProviderType(provider.getType().name());
        identityBO.setExternalId(externalId);
        identityBO.setDisplayName(displayName);
        identityRepository.createIdentity(identityBO);
    }

    private void clearPasswordResetRequired(UserBO user) {
        if (Objects.equals(1, user.getPasswordResetRequired())) {
            user.setPasswordResetRequired(0);
            userCommandRepository.updateUser(user);
        }
    }

    private String resolveUniqueUserName(String userName, String externalId) {
        String baseName = StringUtils.isBlank(userName) ? externalId : userName;
        if (StringUtils.isBlank(baseName)) {
            baseName = "sso_user";
        }
        String candidate = baseName;
        int suffix = 0;
        while (Objects.nonNull(userQueryRepository.getUserByUserName(candidate)) && suffix < 10) {
            suffix++;
            candidate = baseName + "_" + suffix;
        }
        return candidate;
    }

    private String resolveGroupId(SsoProviderConfig provider) {
        if (StringUtils.isNotBlank(provider.getDefaultGroupId())) {
            return provider.getDefaultGroupId();
        }
        List<GroupBO> groups = groupQueryRepository.getGroups();
        if (Objects.isNull(groups) || groups.isEmpty()) {
            return null;
        }
        return groups.get(0).getGroupId();
    }

    private String generateRandomPassword() {
        byte[] passwordBytes = new byte[24];
        SECURE_RANDOM.nextBytes(passwordBytes);
        StringBuilder passwordBuilder = new StringBuilder(passwordBytes.length * 2);
        for (byte passwordByte : passwordBytes) {
            passwordBuilder.append(Character.forDigit((passwordByte >> 4) & 0xF, 16));
            passwordBuilder.append(Character.forDigit(passwordByte & 0xF, 16));
        }
        return passwordBuilder.toString();
    }
}
