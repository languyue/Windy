package com.zj.auth.service;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.audit.ClientRequestInfo;
import com.zj.auth.config.SecurityProperties;
import com.zj.auth.entity.UpdatePassword;
import com.zj.auth.entity.UserSession;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.token.TokenService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.interaction.auth.UserView;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.GroupBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.domain.repository.auth.IGroupQueryRepository;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class UserService {

    private static final int TEMPORARY_PASSWORD_LENGTH = 16;

    /**
     * 临时密码字符集，剔除了 0/O/1/I/l 等易混淆字符
     */
    private static final char[] TEMPORARY_PASSWORD_CHARS =
        "ABCDEFGHJKLMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789".toCharArray();

    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    private static final String BCRYPT_PREFIX_2A = "$2a$";

    private static final String BCRYPT_PREFIX_2B = "$2b$";

    private static final String BCRYPT_PREFIX_2Y = "$2y$";

    private static final String ACTOR_USER = "USER";

    private static final String TARGET_USER = "USER";

    private final IdentityProviderRegistry identityProviderRegistry;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final IAuthService authService;
    private final IUserCommandRepository userRepository;
    private final UniqueIdService uniqueIdService;
    private final IGroupQueryRepository groupRepository;
    private final PasswordPolicyService passwordPolicyService;
    private final AuditService auditService;
    private final LoginAttemptService loginAttemptService;
    private final SecurityProperties securityProperties;
    private final IApiTokenCommandRepository apiTokenRepository;

    @Autowired
    public UserService(IdentityProviderRegistry identityProviderRegistry, TokenService tokenService,
                       PasswordEncoder passwordEncoder, IAuthService authService,
                       IUserCommandRepository userRepository, UniqueIdService uniqueIdService,
                       IGroupQueryRepository groupRepository, PasswordPolicyService passwordPolicyService,
                       AuditService auditService, LoginAttemptService loginAttemptService,
                       SecurityProperties securityProperties,
                       IApiTokenCommandRepository apiTokenRepository) {
        this.identityProviderRegistry = identityProviderRegistry;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.userRepository = userRepository;
        this.uniqueIdService = uniqueIdService;
        this.groupRepository = groupRepository;
        this.passwordPolicyService = passwordPolicyService;
        this.auditService = auditService;
        this.loginAttemptService = loginAttemptService;
        this.securityProperties = Objects.isNull(securityProperties)
            ? new SecurityProperties() : securityProperties;
        this.apiTokenRepository = apiTokenRepository;
    }

    /**
     * 登录编排：按认证方式路由到 Provider 校验凭证，再签发 Web 会话 token。
     * 登录成功、失败与账号锁定均记录审计事件。
     */
    public LoginResult login(LoginRequest loginRequest) {
        if (Objects.isNull(loginRequest)) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        LoginType loginType = Objects.isNull(loginRequest.getLoginType())
            ? LoginType.LOCAL : loginRequest.getLoginType();
        HttpServletRequest request = ClientRequestInfo.currentRequest();
        String loginIp = ClientRequestInfo.getClientIp(request);
        String userAgent = ClientRequestInfo.getUserAgent(request);
        try {
            if (LoginType.LOCAL == loginType && securityProperties.getLogin().isSsoOnly()) {
                throw new ApiException(ErrorCode.USER_LOCAL_LOGIN_DISABLED);
            }
            IdentityProvider identityProvider = identityProviderRegistry.getProvider(loginType);
            UserBO user = identityProvider.authenticate(loginRequest);
            checkUserStatus(user);
            checkTemporaryPassword(user);
            return completeLogin(user, loginType, loginIp, userAgent,
                loginRequest.getProviderId());
        } catch (CommonException e) {
            recordLoginFailure(loginRequest, loginType, loginIp, e.getCode(), e.getMsg());
            throw e;
        } catch (RuntimeException e) {
            recordLoginFailure(loginRequest, loginType, loginIp, ErrorCode.ERROR.getCode(),
                e.getMessage());
            throw e;
        }
    }

    /**
     * 使用一次性刷新凭证换取新的访问令牌
     */
    public LoginResult refreshToken(String refreshToken) {
        return tokenService.refreshSession(refreshToken);
    }

    public UserBO getUser() {
        String currentUserId = authService.getCurrentUserId();
        return userRepository.getUserByUserId(currentUserId);
    }

    public UserBO getUser(String userId) {
        return userRepository.getUserByUserId(userId);
    }

    public UserView getUserView() {
        return toViewWithGroup(getUser());
    }

    public UserView getUserView(String userId) {
        return toViewWithGroup(getUser(userId));
    }

    public PageSize<UserBO> getGroupUsers(String groupId, Integer page, Integer size) {
        return userRepository.getGroupUserPage(groupId, page, size);
    }

    public PageSize<UserView> getGroupUserViews(String groupId, Integer page, Integer size) {
        PageSize<UserBO> userPage = getGroupUsers(groupId, page, size);
        List<UserView> views = Objects.isNull(userPage.getData())
            ? Collections.emptyList()
            : userPage.getData().stream().map(this::toView).collect(Collectors.toList());
        PageSize<UserView> viewPage = new PageSize<>(views);
        viewPage.setTotal(userPage.getTotal());
        return viewPage;
    }

    public List<UserView> getUserViewsByName(String name) {
        return getUserByName(name).stream().map(this::toView).collect(Collectors.toList());
    }

    public Boolean createUser(UserBO userBO) {
        String rawPassword = userBO.getPassword();
        if (isBcrypt(rawPassword)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        passwordPolicyService.validateStrength(userBO.getUserName(), rawPassword);
        userBO.setUserId(uniqueIdService.getUniqueId());
        userBO.setPassword(passwordEncoder.encode(rawPassword));
        userBO.setSalt(null);
        userBO.setPasswordResetRequired(1);
        userBO.setPasswordUpdateTime(System.currentTimeMillis());
        Boolean result = userRepository.createUser(userBO);
        passwordPolicyService.recordPassword(userBO.getUserId(), userBO.getPassword());

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("userName", userBO.getUserName());
        detail.put("nickName", userBO.getNickName());
        detail.put("groupId", userBO.getGroupId());
        detail.put("status", userBO.getStatus());
        recordAdminAudit("user.create", AuditRiskLevel.MEDIUM, userBO.getUserId(),
            userBO.getUserName(), detail);
        return result;
    }

    /**
     * 更新用户：只接受允许修改的字段，状态、组织或密码变更会立即吊销该用户全部 Web 会话。
     */
    public Boolean updateUser(String userId, UserBO userBO) {
        UserBO existing = getUser(userId);
        if (Objects.isNull(existing)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        UserBO update = new UserBO();
        update.setUserId(userId);
        if (Objects.nonNull(userBO.getNickName())) {
            update.setNickName(userBO.getNickName());
        }
        if (Objects.nonNull(userBO.getGroupId())) {
            update.setGroupId(userBO.getGroupId());
        }
        if (Objects.nonNull(userBO.getStatus())) {
            update.setStatus(userBO.getStatus());
        }
        String targetUserName = existing.getUserName();
        if (StringUtils.isNotBlank(userBO.getUserName())
            && !Objects.equals(userBO.getUserName(), existing.getUserName())) {
            update.setUserName(userBO.getUserName());
            targetUserName = userBO.getUserName();
        }

        boolean passwordChanged = false;
        if (StringUtils.isNotBlank(userBO.getPassword())) {
            if (isBcrypt(userBO.getPassword())) {
                log.warn("ignore client submitted password hash on user update, userId={}", userId);
            } else {
                passwordPolicyService.validateStrength(targetUserName, userBO.getPassword());
                update.setPassword(passwordEncoder.encode(userBO.getPassword()));
                update.setSalt(null);
                update.setPasswordResetRequired(1);
                update.setPasswordUpdateTime(System.currentTimeMillis());
                passwordChanged = true;
            }
        }
        Boolean result = userRepository.updateUser(update);
        if (passwordChanged) {
            userRepository.updatePasswordExpireTime(userId, null);
            passwordPolicyService.recordPassword(userId, update.getPassword());
        }
        boolean identityChanged = isIdentityChanged(existing, update);
        boolean sessionsRevoked = identityChanged || passwordChanged;
        if (sessionsRevoked) {
            log.info("user identity or password changed, revoke all sessions, userId={}", userId);
            tokenService.revokeAllWebSessions(userId);
        }
        boolean userDisabled = Objects.equals(UserStatus.DISABLE.getType(), update.getStatus())
            && !Objects.equals(UserStatus.DISABLE.getType(), existing.getStatus());
        if (userDisabled) {
            log.info("user disabled, revoke all api tokens, userId={}", userId);
            apiTokenRepository.revokeTokensByUserId(userId);
        }

        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("userName", update.getUserName());
        detail.put("nickName", update.getNickName());
        detail.put("groupId", update.getGroupId());
        detail.put("status", update.getStatus());
        detail.put("passwordChanged", passwordChanged);
        detail.put("sessionsRevoked", sessionsRevoked);
        detail.put("apiTokensRevoked", userDisabled);
        recordAdminAudit("user.update", AuditRiskLevel.MEDIUM, userId, existing.getUserName(),
            detail);
        return result;
    }

    /**
     * 判断更新用户时是否需要校验当前登录用户密码：仅修改昵称无需校验，
     * 涉及密码、用户名、组织或状态变更时仍需二次确认。
     */
    public boolean requiresReauthForUpdate(String userId, UserBO userBO) {
        if (Objects.isNull(userBO) || StringUtils.isNotBlank(userBO.getPassword())) {
            return true;
        }
        UserBO existing = getUser(userId);
        if (Objects.isNull(existing)) {
            return false;
        }
        boolean userNameChanged = StringUtils.isNotBlank(userBO.getUserName())
            && !Objects.equals(userBO.getUserName(), existing.getUserName());
        boolean groupChanged = Objects.nonNull(userBO.getGroupId())
            && !Objects.equals(userBO.getGroupId(), existing.getGroupId());
        boolean statusChanged = Objects.nonNull(userBO.getStatus())
            && !Objects.equals(userBO.getStatus(), existing.getStatus());
        return userNameChanged || groupChanged || statusChanged;
    }

    public Boolean deleteUser(String userId) {
        UserBO existing = getUser(userId);
        tokenService.revokeAllWebSessions(userId);
        apiTokenRepository.revokeTokensByUserId(userId);
        Boolean result = userRepository.deleteUser(userId);
        passwordPolicyService.clearHistory(userId);
        recordAdminAudit("user.delete", AuditRiskLevel.HIGH, userId,
            Objects.isNull(existing) ? null : existing.getUserName(), null);
        return result;
    }

    public List<UserBO> getUserByName(String name) {
        return userRepository.fuzzyQueryUserName(name);
    }

    /**
     * 修改密码，仅允许修改当前登录用户自己的密码；成功后强制重新登录。
     */
    public Boolean updatePassword(String userId, UpdatePassword updatePassword) {
        String currentUserId = authService.getCurrentUserId();
        if (!Objects.equals(userId, currentUserId)) {
            log.info("user try to update password of others, current={} target={}", currentUserId,
                userId);
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }

        UserBO user = getUser(userId);
        if (Objects.isNull(user)) {
            log.info("user id not find = {}", userId);
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }

        if (!passwordMatches(updatePassword.getOldPassword(), user.getPassword())) {
            log.info("user old password not match ={}", userId);
            auditService.record(new AuditEvent()
                .setCategory(AuditCategory.AUTH)
                .setAction("auth.password.change")
                .setOutcome(AuditOutcome.FAILURE)
                .setRiskLevel(AuditRiskLevel.MEDIUM)
                .setTargetType(TARGET_USER)
                .setTargetId(userId)
                .setTargetName(user.getUserName())
                .setErrorCode(ErrorCode.USER_PASSWORD_ERROR.getCode())
                .setErrorMessage(ErrorCode.USER_PASSWORD_ERROR.getMessage()));
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }

        passwordPolicyService.validateNewPassword(user, updatePassword.getNewPassword());
        long now = System.currentTimeMillis();
        user.setPassword(passwordEncoder.encode(updatePassword.getNewPassword()));
        user.setSalt(null);
        user.setPasswordResetRequired(0);
        user.setPasswordUpdateTime(now);
        user.setPasswordExpireTime(null);
        user.setUpdateTime(now);
        Boolean result = userRepository.updateUser(user);
        userRepository.updatePasswordExpireTime(userId, null);
        passwordPolicyService.recordPassword(userId, user.getPassword());
        tokenService.revokeAllWebSessions(userId);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.password.change")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType(TARGET_USER)
            .setTargetId(userId)
            .setTargetName(user.getUserName()));
        return result;
    }

    /**
     * 管理员重置密码：生成一次性随机临时密码并返回给管理员，用户首次登录必须修改密码。
     */
    public ResetPasswordResult resetPassword(String userId) {
        UserBO user = getUser(userId);
        if (Objects.isNull(user)) {
            log.info("user id not find = {}", userId);
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        String temporaryPassword = generateTemporaryPassword();
        long now = System.currentTimeMillis();
        user.setPassword(passwordEncoder.encode(temporaryPassword));
        user.setSalt(null);
        user.setPasswordResetRequired(1);
        user.setPasswordUpdateTime(now);
        user.setUpdateTime(now);
        int temporaryExpireHours = securityProperties.getPassword().getTemporaryExpireHours();
        Long passwordExpireTime = temporaryExpireHours > 0
            ? now + temporaryExpireHours * 60L * 60L * 1000L : null;
        user.setPasswordExpireTime(passwordExpireTime);
        userRepository.updateUser(user);
        userRepository.updatePasswordExpireTime(userId, passwordExpireTime);
        passwordPolicyService.recordPassword(userId, user.getPassword());
        tokenService.revokeAllWebSessions(userId);
        recordAdminAudit("user.reset_password", AuditRiskLevel.HIGH, userId, user.getUserName(),
            null);
        return new ResetPasswordResult(temporaryPassword, passwordExpireTime);
    }

    /**
     * 管理员解锁被登录失败锁定的账号：清空失败计数与锁定标记。
     */
    public Boolean unlockAccount(String userId) {
        UserBO user = getUser(userId);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        loginAttemptService.unlock(user.getUserName());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("userName", user.getUserName());
        recordAdminAudit("user.unlock", AuditRiskLevel.MEDIUM, userId, user.getUserName(), detail);
        return true;
    }

    private void recordLoginFailure(LoginRequest loginRequest, LoginType loginType, String loginIp,
        String errorCode, String errorMessage) {
        boolean locked = Objects.equals(ErrorCode.USER_ACCOUNT_LOCKED.getCode(), errorCode);
        String userName = StringUtils.isBlank(loginRequest.getUserName())
            ? null : loginRequest.getUserName().trim();
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("loginType", loginType.name());
        if (StringUtils.isNotBlank(loginRequest.getProviderId())) {
            detail.put("providerId", loginRequest.getProviderId());
        }
        detail.put("loginIp", loginIp);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction(locked ? "auth.login.locked" : "auth.login")
            .setOutcome(AuditOutcome.FAILURE)
            .setRiskLevel(locked ? AuditRiskLevel.HIGH : AuditRiskLevel.MEDIUM)
            .setActorName(userName)
            .setTargetType(TARGET_USER)
            .setTargetName(userName)
            .setErrorCode(errorCode)
            .setErrorMessage(errorMessage)
            .setDetail(auditService.serializeDetail(detail)));
    }

    private void recordAdminAudit(String action, AuditRiskLevel riskLevel, String targetId,
        String targetName, Map<String, Object> detail) {
        AuditEvent event = new AuditEvent()
            .setCategory(AuditCategory.ADMIN)
            .setAction(action)
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(riskLevel)
            .setTargetType(TARGET_USER)
            .setTargetId(targetId)
            .setTargetName(targetName);
        if (Objects.nonNull(detail)) {
            event.setDetail(auditService.serializeDetail(detail));
        }
        auditService.record(event);
    }

    private void markPasswordResetRequired(UserBO user) {
        try {
            user.setUpdateTime(System.currentTimeMillis());
            userRepository.updateUser(user);
        } catch (Exception e) {
            log.warn("mark password reset required failed, userId={}", user.getUserId(), e);
        }
    }

    /**
     * 凭证校验通过后创建会话、记录登录成功信息并写入审计事件
     */
    private LoginResult completeLogin(UserBO user, LoginType loginType,
        String loginIp, String userAgent, String providerId) {
        if (passwordPolicyService.isPasswordExpired(user)) {
            user.setPasswordResetRequired(1);
            markPasswordResetRequired(user);
        }
        UserSession userSession = new UserSession(user);
        userSession.setLoginType(loginType);
        userSession.setLoginIp(loginIp);
        userSession.setUserAgent(userAgent);
        LoginResult loginResult = tokenService.createWebSessionToken(userSession);
        recordLoginSuccess(user, loginIp);
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("loginType", Objects.isNull(loginType) ? null : loginType.name());
        if (StringUtils.isNotBlank(providerId)) {
            detail.put("providerId", providerId);
        }
        detail.put("loginIp", loginIp);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.login")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.LOW)
            .setActorId(user.getUserId())
            .setActorName(user.getUserName())
            .setActorType(ACTOR_USER)
            .setTargetType(TARGET_USER)
            .setTargetId(user.getUserId())
            .setTargetName(user.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
        return loginResult;
    }

    private void recordLoginSuccess(UserBO user, String loginIp) {
        try {
            userRepository.updateLoginSuccess(user.getUserId(), loginIp,
                System.currentTimeMillis());
        } catch (Exception e) {
            log.warn("record login success info failed, userId={}", user.getUserId(), e);
        }
    }

    /**
     * 临时密码已过期时拒绝登录，要求管理员重新重置密码
     */
    private void checkTemporaryPassword(UserBO user) {
        if (isTemporaryPasswordExpired(user)) {
            log.info("temporary password expired, userId={}", user.getUserId());
            throw new ApiException(ErrorCode.TEMP_PASSWORD_EXPIRED);
        }
    }

    private boolean isTemporaryPasswordExpired(UserBO user) {
        if (Objects.isNull(user)) {
            return false;
        }
        Long expireTime = user.getPasswordExpireTime();
        return Objects.nonNull(expireTime) && expireTime > 0
            && System.currentTimeMillis() > expireTime;
    }

    /**
     * 查询用户锁定截止时间：优先缓存中的登录失败锁定，其次库中持久化且未过期的锁定状态
     */
    private Long resolveLockUntil(UserBO user) {
        if (Objects.isNull(user)) {
            return null;
        }
        if (Objects.nonNull(loginAttemptService)) {
            try {
                Long lockUntil = loginAttemptService.getLockUntilMillis(user.getUserName());
                if (Objects.nonNull(lockUntil)) {
                    return lockUntil;
                }
            } catch (Exception e) {
                log.warn("resolve lock state from cache failed, userId={}", user.getUserId(), e);
            }
        }
        Long lockUntil = user.getLockUntil();
        if (Objects.nonNull(lockUntil) && lockUntil > System.currentTimeMillis()) {
            return lockUntil;
        }
        return null;
    }

    private void checkUserStatus(UserBO user) {
        if (Objects.equals(UserStatus.DISABLE.getType(), user.getStatus())) {
            log.info("user was blocked, userId={}", user.getUserId());
            throw new ApiException(ErrorCode.USER_WAS_BLOCKED);
        }
    }

    private boolean isIdentityChanged(UserBO existing, UserBO update) {
        boolean statusChanged = Objects.nonNull(update.getStatus())
            && !Objects.equals(existing.getStatus(), update.getStatus());
        boolean groupChanged = Objects.nonNull(update.getGroupId())
            && !Objects.equals(existing.getGroupId(), update.getGroupId());
        return statusChanged || groupChanged;
    }

    private String generateTemporaryPassword() {
        StringBuilder password = new StringBuilder(TEMPORARY_PASSWORD_LENGTH);
        for (int i = 0; i < TEMPORARY_PASSWORD_LENGTH; i++) {
            password.append(TEMPORARY_PASSWORD_CHARS[SECURE_RANDOM.nextInt(TEMPORARY_PASSWORD_CHARS.length)]);
        }
        return password.toString();
    }

    /**
     * 单用户视图补充所属组织名称，供个人信息页与用户详情展示
     */
    private UserView toViewWithGroup(UserBO user) {
        UserView view = toView(user);
        if (Objects.isNull(view) || StringUtils.isBlank(view.getGroupId())) {
            return view;
        }
        GroupBO group = groupRepository.getGroup(view.getGroupId());
        if (Objects.nonNull(group)) {
            view.setGroupName(group.getGroupName());
        }
        return view;
    }

    /**
     * 剥离密码、盐等敏感字段，对外只暴露展示所需信息，并汇总锁定与密码过期等派生状态
     */
    private UserView toView(UserBO user) {
        if (Objects.isNull(user)) {
            return null;
        }
        UserView view = new UserView();
        view.setUserId(user.getUserId());
        view.setUserName(user.getUserName());
        view.setNickName(user.getNickName());
        view.setGroupId(user.getGroupId());
        view.setPasswordResetRequired(user.getPasswordResetRequired());
        view.setStatus(user.getStatus());
        view.setCreateTime(user.getCreateTime());
        view.setUpdateTime(user.getUpdateTime());
        view.setLastLoginTime(user.getLastLoginTime());
        view.setLastLoginIp(user.getLastLoginIp());
        Long lockUntil = resolveLockUntil(user);
        view.setLocked(Objects.nonNull(lockUntil));
        view.setLockedUntil(lockUntil);
        view.setPasswordUpdateTime(user.getPasswordUpdateTime());
        view.setPasswordExpired(isTemporaryPasswordExpired(user)
            || passwordPolicyService.isPasswordExpired(user));
        return view;
    }

    public boolean passwordMatches(String rawPassword, String storedPassword) {
        return passwordPolicyService.passwordMatches(rawPassword, storedPassword);
    }

    private boolean isBcrypt(String password) {
        return StringUtils.isNotBlank(password) && (password.startsWith(BCRYPT_PREFIX_2A)
            || password.startsWith(BCRYPT_PREFIX_2B) || password.startsWith(BCRYPT_PREFIX_2Y));
    }
}
