package com.zj.auth.service;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.cache.CacheClient;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.MfaDisableRequest;
import com.zj.contract.interaction.auth.MfaEnableRequest;
import com.zj.contract.interaction.auth.MfaSetupResult;
import com.zj.contract.interaction.auth.MfaStatusView;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 两步验证（TOTP）的绑定、启用、停用与登录校验。
 *
 * <p>绑定流程先下发一次性密钥并缓存 10 分钟，用户提交认证器验证码后才真正启用；
 * 停用属于敏感操作，需要同时校验登录密码与当前验证码。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class MfaService {

    private static final String SETUP_KEY_PREFIX = "mfa:setup:";

    private static final long SETUP_EXPIRE_SECONDS = 600L;

    private static final String TARGET_USER = "USER";

    private final IUserCommandRepository userRepository;

    private final CacheClient cacheClient;

    private final TotpService totpService;

    private final PasswordPolicyService passwordPolicyService;

    private final AuditService auditService;

    private final IAuthService authService;

    public MfaService(IUserCommandRepository userRepository, CacheClient cacheClient,
        TotpService totpService, PasswordPolicyService passwordPolicyService,
        AuditService auditService, IAuthService authService) {
        this.userRepository = userRepository;
        this.cacheClient = cacheClient;
        this.totpService = totpService;
        this.passwordPolicyService = passwordPolicyService;
        this.auditService = auditService;
        this.authService = authService;
    }

    public MfaStatusView getStatus() {
        UserBO user = currentUser();
        return new MfaStatusView(Objects.equals(1, user.getMfaEnabled()));
    }

    /**
     * 生成 TOTP 密钥并缓存待确认的绑定信息
     */
    public MfaSetupResult setup() {
        UserBO user = currentUser();
        if (Objects.equals(1, user.getMfaEnabled())) {
            throw new ApiException(ErrorCode.MFA_ALREADY_ENABLED);
        }
        String secret = totpService.generateSecret();
        cacheClient.set(SETUP_KEY_PREFIX + user.getUserId(), secret, SETUP_EXPIRE_SECONDS);
        long expireTime = System.currentTimeMillis() + SETUP_EXPIRE_SECONDS * 1000L;
        return new MfaSetupResult(secret, totpService.buildOtpauthUri(user.getUserName(), secret),
            expireTime);
    }

    /**
     * 校验绑定验证码后启用两步验证
     */
    public Boolean enable(MfaEnableRequest request) {
        UserBO user = currentUser();
        if (Objects.equals(1, user.getMfaEnabled())) {
            throw new ApiException(ErrorCode.MFA_ALREADY_ENABLED);
        }
        String secret = cacheClient.get(SETUP_KEY_PREFIX + user.getUserId(), String.class);
        if (StringUtils.isBlank(secret)) {
            throw new ApiException(ErrorCode.MFA_SETUP_EXPIRED);
        }
        Long step = totpService.verifyCode(secret,
            Objects.isNull(request) ? null : request.getCode(), user.getMfaLastUsedStep());
        if (Objects.isNull(step)) {
            throw new ApiException(ErrorCode.MFA_CODE_INVALID);
        }
        userRepository.updateMfaState(user.getUserId(), 1, secret, step);
        cacheClient.delete(SETUP_KEY_PREFIX + user.getUserId());
        recordAudit("auth.mfa.enable", AuditRiskLevel.MEDIUM, user);
        return true;
    }

    /**
     * 校验证书密码与验证码后停用两步验证
     */
    public Boolean disable(MfaDisableRequest request) {
        UserBO user = currentUser();
        if (!Objects.equals(1, user.getMfaEnabled())) {
            throw new ApiException(ErrorCode.MFA_NOT_ENABLED);
        }
        String rawPassword = Objects.isNull(request) ? null : request.getPassword();
        if (!passwordPolicyService.passwordMatches(rawPassword, user.getPassword())) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
        Long step = totpService.verifyCode(user.getMfaSecret(),
            Objects.isNull(request) ? null : request.getCode(), user.getMfaLastUsedStep());
        if (Objects.isNull(step)) {
            throw new ApiException(ErrorCode.MFA_CODE_INVALID);
        }
        userRepository.updateMfaState(user.getUserId(), 0, null, null);
        recordAudit("auth.mfa.disable", AuditRiskLevel.HIGH, user);
        return true;
    }

    /**
     * 校验用户提交的两步验证码，命中返回对应时间步，失败返回 null
     */
    public Long verifyCode(UserBO user, String code) {
        if (Objects.isNull(user) || !Objects.equals(1, user.getMfaEnabled())) {
            return null;
        }
        return totpService.verifyCode(user.getMfaSecret(), code, user.getMfaLastUsedStep());
    }

    private UserBO currentUser() {
        String userId = authService.getCurrentUserId();
        if (StringUtils.isBlank(userId)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        UserBO user = userRepository.getUserByUserId(userId);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        return user;
    }

    private void recordAudit(String action, AuditRiskLevel riskLevel, UserBO user) {
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction(action)
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(riskLevel)
            .setActorId(user.getUserId())
            .setActorName(user.getUserName())
            .setActorType(TARGET_USER)
            .setTargetType(TARGET_USER)
            .setTargetId(user.getUserId())
            .setTargetName(user.getUserName()));
    }
}
