package com.zj.auth.service;

import com.zj.auth.entity.UpdatePassword;
import com.zj.auth.entity.UserSession;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.token.TokenService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.exception.ApiException;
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
import com.zj.domain.repository.auth.IGroupQueryRepository;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.security.SecureRandom;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

@Slf4j
@Service
public class UserService {

    private static final int MIN_PASSWORD_LENGTH = 6;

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

    private final IdentityProviderRegistry identityProviderRegistry;
    private final TokenService tokenService;
    private final PasswordEncoder passwordEncoder;
    private final IAuthService authService;
    private final IUserCommandRepository userRepository;
    private final UniqueIdService uniqueIdService;
    private final IGroupQueryRepository groupRepository;

    public UserService(IdentityProviderRegistry identityProviderRegistry, TokenService tokenService,
                       PasswordEncoder passwordEncoder, IAuthService authService,
                       IUserCommandRepository userRepository, UniqueIdService uniqueIdService,
                       IGroupQueryRepository groupRepository) {
        this.identityProviderRegistry = identityProviderRegistry;
        this.tokenService = tokenService;
        this.passwordEncoder = passwordEncoder;
        this.authService = authService;
        this.userRepository = userRepository;
        this.uniqueIdService = uniqueIdService;
        this.groupRepository = groupRepository;
    }

    /**
     * 登录编排：按认证方式路由到 Provider 校验凭证，再签发 Web 会话 token。
     */
    public LoginResult login(LoginRequest loginRequest) {
        IdentityProvider identityProvider = identityProviderRegistry.getProvider(loginRequest.getLoginType());
        UserBO user = identityProvider.authenticate(loginRequest);
        checkUserStatus(user);
        UserSession userSession = new UserSession(user);
        userSession.setLoginType(Objects.isNull(loginRequest.getLoginType())
            ? LoginType.LOCAL : loginRequest.getLoginType());
        return tokenService.createWebSessionToken(userSession);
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
            : userPage.getData().stream().map(UserService::toView).collect(Collectors.toList());
        PageSize<UserView> viewPage = new PageSize<>(views);
        viewPage.setTotal(userPage.getTotal());
        return viewPage;
    }

    public List<UserView> getUserViewsByName(String name) {
        return getUserByName(name).stream().map(UserService::toView).collect(Collectors.toList());
    }

    public Boolean createUser(UserBO userBO) {
        validateRawPassword(userBO);
        userBO.setUserId(uniqueIdService.getUniqueId());
        encodePassword(userBO);
        return userRepository.createUser(userBO);
    }

    /**
     * 更新用户；状态或组织变更会立即吊销该用户 Web 会话，禁用即时生效。
     */
    public Boolean updateUser(String userId, UserBO userBO) {
        UserBO existing = getUser(userId);
        validateRawPassword(userBO);
        userBO.setUserId(userId);
        encodePassword(userBO);
        Boolean result = userRepository.updateUser(userBO);
        if (Objects.nonNull(existing) && isIdentityChanged(existing, userBO)) {
            log.info("user status or group changed, revoke session, userId={}", userId);
            tokenService.revokeWebSession(userId);
        }
        return result;
    }

    public Boolean deleteUser(String userId) {
        tokenService.revokeWebSession(userId);
        return userRepository.deleteUser(userId);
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
            log.info("user try to update password of others, current={} target={}", currentUserId, userId);
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }

        UserBO user = getUser(userId);
        if (Objects.isNull(user)) {
            log.info("user id not find = {}", userId);
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }

        if (!passwordMatches(updatePassword.getOldPassword(), user.getPassword())) {
            log.info("user old password not match ={}", userId);
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }

        validatePasswordStrength(user.getUserName(), updatePassword.getNewPassword());
        if (passwordMatches(updatePassword.getNewPassword(), user.getPassword())) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
        user.setPassword(passwordEncoder.encode(updatePassword.getNewPassword()));
        user.setSalt(null);
        user.setPasswordResetRequired(0);
        Boolean result = userRepository.updateUser(user);
        tokenService.revokeWebSession(userId);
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
        user.setPassword(passwordEncoder.encode(temporaryPassword));
        user.setSalt(null);
        user.setPasswordResetRequired(1);
        userRepository.updateUser(user);
        tokenService.revokeWebSession(userId);
        return new ResetPasswordResult(temporaryPassword);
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
     * 密码强度：至少 6 位，且不能与用户名相同。
     */
    private void validatePasswordStrength(String userName, String rawPassword) {
        if (StringUtils.isBlank(rawPassword) || rawPassword.length() < MIN_PASSWORD_LENGTH
            || StringUtils.equalsIgnoreCase(rawPassword, userName)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ILLEGAL);
        }
    }

    /**
     * 明文密码入库前做强度校验，已加密密码不做二次处理
     */
    private void validateRawPassword(UserBO userBO) {
        if (StringUtils.isBlank(userBO.getPassword()) || isBcrypt(userBO.getPassword())) {
            return;
        }
        validatePasswordStrength(userBO.getUserName(), userBO.getPassword());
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
     * 剥离密码、盐等敏感字段，对外只暴露展示所需信息
     */
    private static UserView toView(UserBO user) {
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
        return view;
    }

    /**
     * 对明文密码统一加密并标记需要重置，避免继续落库明文
     */
    private void encodePassword(UserBO userBO) {
        if (StringUtils.isBlank(userBO.getPassword())) {
            return;
        }
        if (isBcrypt(userBO.getPassword())) {
            return;
        }
        userBO.setPassword(passwordEncoder.encode(userBO.getPassword()));
        userBO.setSalt(null);
        userBO.setPasswordResetRequired(1);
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

    private boolean isBcrypt(String password) {
        return password.startsWith(BCRYPT_PREFIX_2A) || password.startsWith(BCRYPT_PREFIX_2B)
            || password.startsWith(BCRYPT_PREFIX_2Y);
    }
}
