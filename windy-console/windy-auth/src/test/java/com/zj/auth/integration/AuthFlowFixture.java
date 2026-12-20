package com.zj.auth.integration;

import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zj.auth.audit.AuditProperties;
import com.zj.auth.audit.AuditService;
import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.config.CacheProperties;
import com.zj.auth.config.SecurityProperties;
import com.zj.auth.entity.UserSession;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.provider.LocalPasswordIdentityProvider;
import com.zj.auth.service.ApiTokenService;
import com.zj.auth.service.BreachedPasswordChecker;
import com.zj.auth.service.LoginAttemptService;
import com.zj.auth.service.MfaService;
import com.zj.auth.service.PasswordPolicyService;
import com.zj.auth.service.PasswordResetRequestService;
import com.zj.auth.service.PermissionService;
import com.zj.auth.service.ReauthService;
import com.zj.auth.service.TotpService;
import com.zj.auth.service.UserService;
import com.zj.auth.service.UserSessionService;
import com.zj.auth.token.ApiTokenVerifier;
import com.zj.auth.token.JwtSessionTokenVerifier;
import com.zj.auth.token.SecretProvider;
import com.zj.auth.token.TokenDispatcher;
import com.zj.auth.token.TokenService;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.entity.bo.auth.AuditLogBO;
import com.zj.domain.entity.bo.auth.AuditLogQueryBO;
import com.zj.domain.entity.bo.auth.GroupBO;
import com.zj.domain.entity.bo.auth.PasswordResetRequestBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.auth.UserPasswordHistoryBO;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.domain.repository.auth.IAuditLogCommandRepository;
import com.zj.domain.repository.auth.IGroupQueryRepository;
import com.zj.domain.repository.auth.IPasswordResetRequestRepository;
import com.zj.domain.repository.auth.IUserCommandRepository;
import com.zj.domain.repository.auth.IUserPasswordHistoryRepository;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 认证全链路集成测试夹具。
 *
 * <p>用共享内存缓存 + 共享内存仓储装配两个独立的服务节点，模拟多实例共享 Redis 与数据库，
 * 所有服务均为真实实现，仅仓储替换为线程安全的内存假实现。</p>
 *
 * @author guyuelan
 */
class AuthFlowFixture {

    static final String SECRET = "0123456789abcdef0123456789abcdef";

    static final String INITIAL_PASSWORD = "Strong@2026";

    final MemoryCacheClient cacheClient = new MemoryCacheClient(20000);

    final SecurityProperties securityProperties = new SecurityProperties();

    final CacheProperties cacheProperties = new CacheProperties();

    final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);

    final FakeAuthService authService = new FakeAuthService();

    final FakeUserRepository userRepository = new FakeUserRepository();

    final FakePasswordHistoryRepository passwordHistoryRepository =
        new FakePasswordHistoryRepository();

    final FakePasswordResetRequestRepository passwordResetRequestRepository =
        new FakePasswordResetRequestRepository();

    final FakeAuditLogRepository auditLogRepository = new FakeAuditLogRepository();

    final FakeApiTokenRepository apiTokenRepository = new FakeApiTokenRepository();

    final FakeGroupRepository groupRepository = new FakeGroupRepository();

    final TotpService totpService = new TotpService();

    final PermissionService permissionService = mock(PermissionService.class);

    final SecretProvider secretProvider;

    final AuditService auditService;

    final PasswordPolicyService passwordPolicyService;

    final Node nodeA;

    final Node nodeB;

    AuthFlowFixture() throws Exception {
        cacheProperties.setExpire(86400);
        cacheProperties.setRememberExpire(2592000);
        cacheProperties.setAccessExpire(1800);
        cacheProperties.setIdle(7200);

        secretProvider = new SecretProvider();
        Field envSecret = SecretProvider.class.getDeclaredField("envSecret");
        envSecret.setAccessible(true);
        envSecret.set(secretProvider, SECRET);
        secretProvider.initTokenSecret();

        auditService = new AuditService(auditLogRepository, new ObjectMapper(),
            new AuditProperties());
        passwordPolicyService = new PasswordPolicyService(passwordEncoder,
            passwordHistoryRepository, securityProperties,
            new BreachedPasswordChecker(securityProperties));
        userRepository.save(user("u1", "windy", passwordEncoder.encode(INITIAL_PASSWORD), 1,
            "g1"));

        nodeA = buildNode();
        nodeB = buildNode();
    }

    private Node buildNode() {
        Node node = new Node();
        node.tokenService = new TokenService(secretProvider, cacheClient, cacheProperties);
        node.loginAttemptService = new LoginAttemptService(cacheClient, securityProperties,
            userRepository);
        node.localProvider = new LocalPasswordIdentityProvider(userRepository, userRepository,
            passwordEncoder, node.loginAttemptService);
        IdentityProviderRegistry registry = new IdentityProviderRegistry(
            Collections.singletonList(node.localProvider));
        node.mfaService = new MfaService(userRepository, cacheClient, totpService,
            passwordPolicyService, auditService, authService);
        node.userService = new UserService(registry, node.tokenService, passwordEncoder,
            authService, userRepository, new UniqueIdService(), groupRepository,
            passwordPolicyService, auditService, node.loginAttemptService, cacheClient,
            securityProperties, node.mfaService);
        node.reauthService = new ReauthService(userRepository, passwordPolicyService);
        node.userSessionService = new UserSessionService(node.tokenService, auditService);
        node.passwordResetRequestService = new PasswordResetRequestService(
            passwordResetRequestRepository, userRepository, node.userService, cacheClient,
            auditService, authService);
        node.apiTokenService = new ApiTokenService(apiTokenRepository, userRepository,
            permissionService, authService);
        node.apiTokenVerifier = new ApiTokenVerifier(apiTokenRepository, userRepository);
        node.tokenDispatcher = new TokenDispatcher(node.tokenService,
            new JwtSessionTokenVerifier(node.tokenService), node.apiTokenVerifier);
        return node;
    }

    static UserBO user(String userId, String userName, String encodedPassword, int status,
        String groupId) {
        UserBO user = new UserBO();
        user.setUserId(userId);
        user.setUserName(userName);
        user.setNickName(userName);
        user.setGroupId(groupId);
        user.setPassword(encodedPassword);
        user.setStatus(status);
        user.setPasswordResetRequired(0);
        user.setMfaEnabled(0);
        long now = System.currentTimeMillis();
        user.setCreateTime(now);
        user.setUpdateTime(now);
        user.setPasswordUpdateTime(now);
        return user;
    }

    void bindRequest(String ip, String userAgent, Map<String, String> headers) {
        RequestContextHolder.setRequestAttributes(
            new ServletRequestAttributes(request(ip, userAgent, headers)));
    }

    static MockHttpServletRequest request(String ip, String userAgent,
        Map<String, String> headers) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        if (ip != null) {
            request.addHeader("X-Forwarded-For", ip);
        }
        if (userAgent != null) {
            request.addHeader("User-Agent", userAgent);
        }
        if (headers != null) {
            for (Map.Entry<String, String> entry : headers.entrySet()) {
                request.addHeader(entry.getKey(), entry.getValue());
            }
        }
        return request;
    }

    static void setSession(UserSession session) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(session, null, session.getAuthorities()));
    }

    void clearContext() {
        SecurityContextHolder.clearContext();
        RequestContextHolder.resetRequestAttributes();
    }

    /**
     * 单个服务节点的真实组件装配，两个节点共享同一缓存与仓储
     */
    static class Node {

        TokenService tokenService;

        LoginAttemptService loginAttemptService;

        LocalPasswordIdentityProvider localProvider;

        MfaService mfaService;

        UserService userService;

        ReauthService reauthService;

        UserSessionService userSessionService;

        PasswordResetRequestService passwordResetRequestService;

        ApiTokenService apiTokenService;

        ApiTokenVerifier apiTokenVerifier;

        TokenDispatcher tokenDispatcher;
    }

    static class FakeAuthService implements IAuthService {

        private volatile String currentUserId;

        void setCurrentUserId(String currentUserId) {
            this.currentUserId = currentUserId;
        }

        @Override
        public String getCurrentUserId() {
            return currentUserId;
        }

        @Override
        public UserDetail getUserDetail() {
            return null;
        }
    }

    static class FakeUserRepository implements IUserCommandRepository {

        private final Map<String, UserBO> store = new ConcurrentHashMap<>();

        void save(UserBO user) {
            store.put(user.getUserId(), copyUser(user));
        }

        UserBO rawUser(String userId) {
            return store.get(userId);
        }

        @Override
        public UserBO getUserByUserName(String userName) {
            if (userName == null) {
                return null;
            }
            for (UserBO user : store.values()) {
                if (userName.equals(user.getUserName())) {
                    return copyUser(user);
                }
            }
            return null;
        }

        @Override
        public UserBO getUserByUserId(String userId) {
            UserBO user = userId == null ? null : store.get(userId);
            return user == null ? null : copyUser(user);
        }

        @Override
        public PageSize<UserBO> getGroupUserPage(String groupId, Integer page, Integer size) {
            List<UserBO> users = getGroupUserList(groupId);
            PageSize<UserBO> pageSize = new PageSize<>(users);
            pageSize.setTotal(users.size());
            return pageSize;
        }

        @Override
        public List<UserBO> getGroupUserList(String groupId) {
            List<UserBO> users = new ArrayList<>();
            for (UserBO user : store.values()) {
                if (Objects.equals(groupId, user.getGroupId())) {
                    users.add(copyUser(user));
                }
            }
            return users;
        }

        @Override
        public List<UserBO> getUserByUserList(List<String> userIds) {
            List<UserBO> users = new ArrayList<>();
            if (userIds != null) {
                for (String userId : userIds) {
                    UserBO user = store.get(userId);
                    if (user != null) {
                        users.add(copyUser(user));
                    }
                }
            }
            return users;
        }

        @Override
        public List<UserBO> fuzzyQueryUserName(String name) {
            List<UserBO> users = new ArrayList<>();
            for (UserBO user : store.values()) {
                if (name == null
                    || (user.getUserName() != null && user.getUserName().contains(name))) {
                    users.add(copyUser(user));
                }
            }
            return users;
        }

        @Override
        public Boolean createUser(UserBO userBO) {
            store.put(userBO.getUserId(), copyUser(userBO));
            return true;
        }

        @Override
        public Boolean updateUser(UserBO userBO) {
            UserBO existing = store.get(userBO.getUserId());
            if (existing == null) {
                return false;
            }
            if (userBO.getUserName() != null) {
                existing.setUserName(userBO.getUserName());
            }
            if (userBO.getNickName() != null) {
                existing.setNickName(userBO.getNickName());
            }
            if (userBO.getGroupId() != null) {
                existing.setGroupId(userBO.getGroupId());
            }
            if (userBO.getPassword() != null) {
                existing.setPassword(userBO.getPassword());
            }
            if (userBO.getSalt() != null) {
                existing.setSalt(userBO.getSalt());
            }
            if (userBO.getPasswordResetRequired() != null) {
                existing.setPasswordResetRequired(userBO.getPasswordResetRequired());
            }
            if (userBO.getStatus() != null) {
                existing.setStatus(userBO.getStatus());
            }
            if (userBO.getCreateTime() != null) {
                existing.setCreateTime(userBO.getCreateTime());
            }
            if (userBO.getUpdateTime() != null) {
                existing.setUpdateTime(userBO.getUpdateTime());
            }
            if (userBO.getPasswordUpdateTime() != null) {
                existing.setPasswordUpdateTime(userBO.getPasswordUpdateTime());
            }
            if (userBO.getLastLoginTime() != null) {
                existing.setLastLoginTime(userBO.getLastLoginTime());
            }
            if (userBO.getLastLoginIp() != null) {
                existing.setLastLoginIp(userBO.getLastLoginIp());
            }
            if (userBO.getLockUntil() != null) {
                existing.setLockUntil(userBO.getLockUntil());
            }
            if (userBO.getPasswordExpireTime() != null) {
                existing.setPasswordExpireTime(userBO.getPasswordExpireTime());
            }
            if (userBO.getMfaEnabled() != null) {
                existing.setMfaEnabled(userBO.getMfaEnabled());
            }
            if (userBO.getMfaSecret() != null) {
                existing.setMfaSecret(userBO.getMfaSecret());
            }
            if (userBO.getMfaLastUsedStep() != null) {
                existing.setMfaLastUsedStep(userBO.getMfaLastUsedStep());
            }
            return true;
        }

        @Override
        public Boolean deleteUser(String userId) {
            return store.remove(userId) != null;
        }

        @Override
        public void updateLoginSuccess(String userId, String loginIp, long loginTime) {
            UserBO existing = store.get(userId);
            if (existing != null) {
                existing.setLastLoginIp(loginIp);
                existing.setLastLoginTime(loginTime);
            }
        }

        @Override
        public void updateLockUntil(String userId, Long lockUntil) {
            UserBO existing = store.get(userId);
            if (existing != null) {
                existing.setLockUntil(lockUntil);
            }
        }

        @Override
        public void updatePasswordExpireTime(String userId, Long expireTime) {
            UserBO existing = store.get(userId);
            if (existing != null) {
                existing.setPasswordExpireTime(expireTime);
            }
        }

        @Override
        public void updateMfaState(String userId, Integer mfaEnabled, String mfaSecret,
            Long mfaLastUsedStep) {
            UserBO existing = store.get(userId);
            if (existing != null) {
                existing.setMfaEnabled(mfaEnabled);
                existing.setMfaSecret(mfaSecret);
                existing.setMfaLastUsedStep(mfaLastUsedStep);
            }
        }

        private static UserBO copyUser(UserBO source) {
            UserBO target = new UserBO();
            target.setUserId(source.getUserId());
            target.setUserName(source.getUserName());
            target.setNickName(source.getNickName());
            target.setGroupId(source.getGroupId());
            target.setPassword(source.getPassword());
            target.setSalt(source.getSalt());
            target.setPasswordResetRequired(source.getPasswordResetRequired());
            target.setStatus(source.getStatus());
            target.setCreateTime(source.getCreateTime());
            target.setUpdateTime(source.getUpdateTime());
            target.setPasswordUpdateTime(source.getPasswordUpdateTime());
            target.setLastLoginTime(source.getLastLoginTime());
            target.setLastLoginIp(source.getLastLoginIp());
            target.setLockUntil(source.getLockUntil());
            target.setPasswordExpireTime(source.getPasswordExpireTime());
            target.setMfaEnabled(source.getMfaEnabled());
            target.setMfaSecret(source.getMfaSecret());
            target.setMfaLastUsedStep(source.getMfaLastUsedStep());
            return target;
        }
    }

    static class FakePasswordHistoryRepository implements IUserPasswordHistoryRepository {

        private final Map<String, List<UserPasswordHistoryBO>> store = new ConcurrentHashMap<>();

        @Override
        public synchronized List<UserPasswordHistoryBO> getRecentPasswords(String userId,
            int limit) {
            List<UserPasswordHistoryBO> all = store.get(userId);
            if (all == null || all.isEmpty() || limit <= 0) {
                return new ArrayList<>();
            }
            int from = Math.max(0, all.size() - limit);
            List<UserPasswordHistoryBO> result = new ArrayList<>();
            for (int i = all.size() - 1; i >= from; i--) {
                result.add(copy(all.get(i)));
            }
            return result;
        }

        @Override
        public synchronized Boolean createPasswordHistory(UserPasswordHistoryBO history) {
            store.computeIfAbsent(history.getUserId(), key -> new ArrayList<>())
                .add(copy(history));
            return true;
        }

        @Override
        public synchronized Integer trimPasswords(String userId, int keepSize) {
            List<UserPasswordHistoryBO> all = store.get(userId);
            if (all == null || all.size() <= keepSize) {
                return 0;
            }
            int removeCount = all.size() - Math.max(keepSize, 0);
            List<UserPasswordHistoryBO> kept = new ArrayList<>(
                all.subList(removeCount, all.size()));
            store.put(userId, kept);
            return removeCount;
        }

        @Override
        public synchronized Integer deleteByUserId(String userId) {
            List<UserPasswordHistoryBO> removed = store.remove(userId);
            return removed == null ? 0 : removed.size();
        }

        private static UserPasswordHistoryBO copy(UserPasswordHistoryBO source) {
            UserPasswordHistoryBO target = new UserPasswordHistoryBO();
            target.setUserId(source.getUserId());
            target.setPasswordHash(source.getPasswordHash());
            target.setCreateTime(source.getCreateTime());
            return target;
        }
    }

    static class FakePasswordResetRequestRepository implements IPasswordResetRequestRepository {

        private final Map<String, PasswordResetRequestBO> store = new ConcurrentHashMap<>();

        @Override
        public Boolean createRequest(PasswordResetRequestBO request) {
            store.put(request.getRequestId(), copy(request));
            return true;
        }

        @Override
        public void updateRequestStatus(String requestId, Integer status, String handleBy,
            String handleByName, String remark, long updateTime) {
            PasswordResetRequestBO existing = store.get(requestId);
            if (existing != null) {
                existing.setStatus(status);
                existing.setHandleBy(handleBy);
                existing.setHandleByName(handleByName);
                existing.setRemark(remark);
                existing.setUpdateTime(updateTime);
            }
        }

        @Override
        public PasswordResetRequestBO getByRequestId(String requestId) {
            PasswordResetRequestBO request = store.get(requestId);
            return request == null ? null : copy(request);
        }

        @Override
        public List<PasswordResetRequestBO> queryRequests(Integer status) {
            List<PasswordResetRequestBO> result = new ArrayList<>();
            for (PasswordResetRequestBO request : store.values()) {
                if (status == null || Objects.equals(status, request.getStatus())) {
                    result.add(copy(request));
                }
            }
            return result;
        }

        @Override
        public PasswordResetRequestBO findPendingByUserId(String userId) {
            for (PasswordResetRequestBO request : store.values()) {
                if (Objects.equals(0, request.getStatus())
                    && Objects.equals(userId, request.getUserId())) {
                    return copy(request);
                }
            }
            return null;
        }

        private static PasswordResetRequestBO copy(PasswordResetRequestBO source) {
            PasswordResetRequestBO target = new PasswordResetRequestBO();
            target.setRequestId(source.getRequestId());
            target.setUserId(source.getUserId());
            target.setUserName(source.getUserName());
            target.setStatus(source.getStatus());
            target.setRequestIp(source.getRequestIp());
            target.setHandleBy(source.getHandleBy());
            target.setHandleByName(source.getHandleByName());
            target.setRemark(source.getRemark());
            target.setCreateTime(source.getCreateTime());
            target.setUpdateTime(source.getUpdateTime());
            return target;
        }
    }

    static class FakeAuditLogRepository implements IAuditLogCommandRepository {

        private final CopyOnWriteArrayList<AuditLogBO> logs = new CopyOnWriteArrayList<>();

        List<AuditLogBO> all() {
            return new ArrayList<>(logs);
        }

        List<String> actions() {
            return logs.stream().map(AuditLogBO::getAction).collect(Collectors.toList());
        }

        @Override
        public Boolean createAuditLog(AuditLogBO auditLogBO) {
            logs.add(auditLogBO);
            return true;
        }

        @Override
        public Integer deleteAuditLogsBefore(long createTimeBefore) {
            AtomicInteger removed = new AtomicInteger();
            logs.removeIf(log -> {
                if (log.getCreateTime() != null && log.getCreateTime() < createTimeBefore) {
                    removed.incrementAndGet();
                    return true;
                }
                return false;
            });
            return removed.get();
        }

        @Override
        public PageSize<AuditLogBO> queryAuditLogs(AuditLogQueryBO query, int page, int size) {
            PageSize<AuditLogBO> pageSize = new PageSize<>(new ArrayList<>(logs));
            pageSize.setTotal(logs.size());
            return pageSize;
        }

        @Override
        public List<AuditLogBO> exportAuditLogs(AuditLogQueryBO query, int maxRows) {
            return new ArrayList<>(logs.subList(0, Math.min(Math.max(maxRows, 0), logs.size())));
        }
    }

    static class FakeApiTokenRepository implements IApiTokenCommandRepository {

        private final Map<String, ApiTokenBO> store = new ConcurrentHashMap<>();

        @Override
        public Boolean createToken(ApiTokenBO apiTokenBO) {
            store.put(apiTokenBO.getTokenId(), copy(apiTokenBO));
            return true;
        }

        @Override
        public Boolean updateToken(ApiTokenBO apiTokenBO) {
            if (!store.containsKey(apiTokenBO.getTokenId())) {
                return false;
            }
            store.put(apiTokenBO.getTokenId(), copy(apiTokenBO));
            return true;
        }

        @Override
        public Boolean deleteToken(String tokenId) {
            return store.remove(tokenId) != null;
        }

        @Override
        public Boolean updateLastUsedTime(String tokenId, Long lastUsedTime) {
            ApiTokenBO existing = store.get(tokenId);
            if (existing == null) {
                return false;
            }
            existing.setLastUsedTime(lastUsedTime);
            return true;
        }

        @Override
        public List<ApiTokenBO> getTokensByUserId(String userId) {
            List<ApiTokenBO> result = new ArrayList<>();
            for (ApiTokenBO token : store.values()) {
                if (Objects.equals(userId, token.getUserId())) {
                    result.add(copy(token));
                }
            }
            return result;
        }

        @Override
        public ApiTokenBO getTokenByTokenId(String tokenId) {
            ApiTokenBO token = store.get(tokenId);
            return token == null ? null : copy(token);
        }

        @Override
        public ApiTokenBO getTokenByHash(String tokenHash) {
            for (ApiTokenBO token : store.values()) {
                if (Objects.equals(tokenHash, token.getTokenHash())) {
                    return copy(token);
                }
            }
            return null;
        }

        private static ApiTokenBO copy(ApiTokenBO source) {
            ApiTokenBO target = new ApiTokenBO();
            target.setTokenId(source.getTokenId());
            target.setUserId(source.getUserId());
            target.setTokenName(source.getTokenName());
            target.setTokenHash(source.getTokenHash());
            target.setScopeType(source.getScopeType());
            target.setScopeResources(source.getScopeResources());
            target.setScopeOperate(source.getScopeOperate());
            target.setExpireTime(source.getExpireTime());
            target.setStatus(source.getStatus());
            target.setCreateTime(source.getCreateTime());
            target.setLastUsedTime(source.getLastUsedTime());
            return target;
        }
    }

    static class FakeGroupRepository implements IGroupQueryRepository {

        @Override
        public List<GroupBO> getGroups() {
            return Collections.emptyList();
        }

        @Override
        public GroupBO getGroup(String groupId) {
            return null;
        }
    }
}
