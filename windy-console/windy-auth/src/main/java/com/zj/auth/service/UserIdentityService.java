package com.zj.auth.service;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.contract.interaction.auth.UserIdentityBindRequest;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.auth.UserIdentityBO;
import com.zj.domain.repository.auth.IUserIdentityCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 管理员维护用户与外部 SSO 身份绑定关系的服务。
 *
 * @author guyuelan
 */
@Service
public class UserIdentityService {

    private static final String TARGET_USER = "USER";

    private final SsoProperties ssoProperties;

    private final IUserIdentityCommandRepository identityRepository;

    private final IUserQueryRepository userQueryRepository;

    private final AuditService auditService;

    public UserIdentityService(SsoProperties ssoProperties,
        IUserIdentityCommandRepository identityRepository,
        IUserQueryRepository userQueryRepository, AuditService auditService) {
        this.ssoProperties = ssoProperties;
        this.identityRepository = identityRepository;
        this.userQueryRepository = userQueryRepository;
        this.auditService = auditService;
    }

    public List<UserIdentityBO> listIdentities(String userId) {
        List<UserIdentityBO> identities = identityRepository.getIdentitiesByUserId(userId);
        return Objects.isNull(identities) ? Collections.emptyList() : identities;
    }

    /**
     * 将外部身份绑定到平台用户
     */
    public Boolean bindIdentity(String userId, UserIdentityBindRequest request) {
        UserBO user = userQueryRepository.getUserByUserId(userId);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        if (Objects.isNull(request) || StringUtils.isBlank(request.getProviderId())
            || StringUtils.isBlank(request.getExternalId())) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        SsoProviderConfig provider = findProvider(request.getProviderId());
        String externalId = request.getExternalId().trim();
        UserIdentityBO existing = identityRepository.getIdentity(provider.getProviderId(),
            externalId);
        if (Objects.nonNull(existing)) {
            throw new ApiException(ErrorCode.IDENTITY_ALREADY_BOUND);
        }
        UserIdentityBO identity = new UserIdentityBO();
        identity.setUserId(userId);
        identity.setProviderId(provider.getProviderId());
        identity.setProviderType(provider.getType().name());
        identity.setExternalId(externalId);
        identity.setDisplayName(StringUtils.isBlank(request.getDisplayName())
            ? user.getNickName() : request.getDisplayName());
        Boolean result = identityRepository.createIdentity(identity);

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("providerId", provider.getProviderId());
        detail.put("providerType", provider.getType().name());
        detail.put("externalId", externalId);
        detail.put("displayName", identity.getDisplayName());
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.ADMIN)
            .setAction("user.bind_identity")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType(TARGET_USER)
            .setTargetId(userId)
            .setTargetName(user.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
        return result;
    }

    /**
     * 解除用户与外部身份的绑定关系
     */
    public Boolean unbindIdentity(String userId, String providerId, String externalId) {
        if (StringUtils.isBlank(providerId) || StringUtils.isBlank(externalId)) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        UserIdentityBO identity = identityRepository.getIdentity(providerId, externalId);
        if (Objects.isNull(identity) || !Objects.equals(userId, identity.getUserId())) {
            throw new ApiException(ErrorCode.IDENTITY_NOT_BOUND);
        }
        Boolean result = identityRepository.deleteIdentity(providerId, externalId);
        UserBO user = userQueryRepository.getUserByUserId(userId);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("providerId", providerId);
        detail.put("externalId", externalId);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.ADMIN)
            .setAction("user.unbind_identity")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType(TARGET_USER)
            .setTargetId(userId)
            .setTargetName(Objects.isNull(user) ? null : user.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
        return result;
    }

    private SsoProviderConfig findProvider(String providerId) {
        List<SsoProviderConfig> providers = ssoProperties.getProviders();
        if (Objects.nonNull(providers)) {
            for (SsoProviderConfig provider : providers) {
                if (Objects.equals(providerId, provider.getProviderId())
                    && Objects.nonNull(provider.getType())) {
                    return provider;
                }
            }
        }
        throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
    }
}
