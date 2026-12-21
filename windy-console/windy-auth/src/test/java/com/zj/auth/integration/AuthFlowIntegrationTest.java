package com.zj.auth.integration;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UpdatePassword;
import com.zj.auth.entity.UserSession;
import com.zj.auth.token.CallerContext;
import com.zj.contract.interaction.auth.ApiTokenView;
import com.zj.contract.interaction.auth.CreateApiTokenRequest;
import com.zj.contract.interaction.auth.CreateApiTokenResult;
import com.zj.contract.interaction.auth.ForgotPasswordRequest;
import com.zj.contract.interaction.auth.ForgotPasswordResult;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.MfaEnableRequest;
import com.zj.contract.interaction.auth.MfaLoginRequest;
import com.zj.contract.interaction.auth.MfaSetupResult;
import com.zj.contract.interaction.auth.PasswordResetRequestView;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.contract.interaction.auth.UserSessionView;
import com.zj.contract.interaction.auth.UserView;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 认证全链路端到端集成测试。
 *
 * <p>覆盖登录、跨实例鉴权、刷新令牌轮换、二次确认改密、多端会话与管理员强制下线、
 * API Token 签发/鉴权/吊销、MFA、临时密码过期、忘记密码与限流、并发锁定与数据库兜底、
 * 以及多实例共享缓存下的并发刷新与并发限流场景。</p>
 *
 * @author guyuelan
 */
public class AuthFlowIntegrationTest {

    private static final String WRONG_CODE = "12x456";

    private AuthFlowFixture fixture;

    @BeforeEach
    void setUp() throws Exception {
        fixture = new AuthFlowFixture();
    }

    @AfterEach
    void tearDown() {
        fixture.clearContext();
    }

    @Test
    void fullChainFromLoginToPasswordChangeSessionRevokeAndApiToken() {
        AuthFlowFixture f = fixture;
        f.bindRequest("10.0.0.8", "JUnitBrowser/1.0", null);

        LoginResult login = f.nodeA.userService.login(loginRequest("windy", "Strong@2026"));
        assertNotNull(login.getToken());
        assertNotNull(login.getRefreshToken());
        assertEquals(TokenType.WEB_SESSION, login.getTokenType());
        assertEquals(604800, login.getExpireTime());
        assertFalse(Boolean.TRUE.equals(login.getMfaRequired()));
        assertEquals("10.0.0.8", f.userRepository.getUserByUserId("u1").getLastLoginIp());
        assertNotNull(f.userRepository.getUserByUserId("u1").getLastLoginTime());

        UserView userView = f.nodeB.userService.getUserView("u1");
        assertEquals("10.0.0.8", userView.getLastLoginIp());
        assertFalse(Boolean.TRUE.equals(userView.getLocked()));
        assertFalse(Boolean.TRUE.equals(userView.getMfaEnabled()));

        CallerContext caller = f.nodeB.tokenDispatcher.resolve(bearerRequest(login.getToken()));
        assertNotNull(caller);
        assertEquals("u1", caller.getUserSession().getUserId());
        assertEquals(TokenType.WEB_SESSION, caller.getUserSession().getTokenType());
        assertEquals("10.0.0.8", caller.getUserSession().getLoginIp());
        assertEquals("JUnitBrowser/1.0", caller.getUserSession().getUserAgent());

        LoginResult refreshed = f.nodeB.userService.refreshToken(login.getRefreshToken());
        assertNotNull(refreshed.getToken());
        assertNotEquals(login.getToken(), refreshed.getToken());
        assertNull(f.nodeA.tokenService.verifyWebToken(login.getToken()),
            "刷新后旧访问令牌应立即失效");
        assertNotNull(f.nodeA.tokenService.verifyWebToken(refreshed.getToken()));
        assertApiException(ErrorCode.USER_SESSION_REFRESH_INVALID,
            () -> f.nodeA.userService.refreshToken(login.getRefreshToken()));

        UserSession session = f.nodeA.tokenService.verifyWebToken(refreshed.getToken());
        assertNotNull(session);
        AuthFlowFixture.setSession(session);
        assertApiException(ErrorCode.REAUTH_REQUIRED, () -> f.nodeA.reauthService.requireReauth());
        f.bindRequest("10.0.0.8", "JUnitBrowser/1.0",
            Collections.singletonMap(Constants.REAUTH_PASSWORD_HEADER, "Wrong@2026"));
        assertApiException(ErrorCode.REAUTH_PASSWORD_ERROR,
            () -> f.nodeA.reauthService.requireReauth());
        f.bindRequest("10.0.0.8", "JUnitBrowser/1.0",
            Collections.singletonMap(Constants.REAUTH_PASSWORD_HEADER, "Strong@2026"));
        assertDoesNotThrow(() -> f.nodeA.reauthService.requireReauth());

        f.authService.setCurrentUserId("u1");
        UpdatePassword updatePassword = new UpdatePassword();
        updatePassword.setOldPassword("Strong@2026");
        updatePassword.setNewPassword("NewPass@2026");
        assertTrue(f.nodeA.userService.updatePassword("u1", updatePassword));

        assertNull(f.nodeB.tokenService.verifyWebToken(refreshed.getToken()),
            "改密后应吊销全部旧会话");
        assertTrue(f.nodeB.tokenService.listWebSessions("u1").isEmpty());
        assertApiException(ErrorCode.USER_SESSION_REFRESH_INVALID,
            () -> f.nodeB.userService.refreshToken(refreshed.getRefreshToken()));

        f.bindRequest("10.0.0.8", "JUnitBrowser/1.0", null);
        assertApiException(ErrorCode.USER_PASSWORD_ERROR,
            () -> f.nodeA.userService.login(loginRequest("windy", "Strong@2026")));
        LoginResult secondLogin = f.nodeB.userService.login(loginRequest("windy", "NewPass@2026"));
        assertNotNull(secondLogin.getToken());

        f.bindRequest("10.0.0.9", "JUnitTablet/2.0", null);
        LoginResult tabletLogin = f.nodeA.userService.login(loginRequest("windy", "NewPass@2026"));
        assertNotNull(tabletLogin.getToken());

        UserSession firstSession = f.nodeA.tokenService.verifyWebToken(secondLogin.getToken());
        assertNotNull(firstSession);
        AuthFlowFixture.setSession(firstSession);
        List<UserSessionView> sessions = f.nodeA.userSessionService.listSessions();
        assertEquals(2, sessions.size());
        UserSessionView currentView = null;
        for (UserSessionView view : sessions) {
            if (Boolean.TRUE.equals(view.getCurrent())) {
                currentView = view;
            }
        }
        assertNotNull(currentView);
        assertEquals(firstSession.getSessionId(), currentView.getSessionId());
        assertEquals("10.0.0.8", currentView.getLoginIp());
        assertEquals("JUnitBrowser/1.0", currentView.getUserAgent());
        assertNotNull(currentView.getIdleExpireTime());

        UserSession tabletSession = f.nodeA.tokenService.verifyWebToken(tabletLogin.getToken());
        assertNotNull(tabletSession);
        assertTrue(f.nodeB.userSessionService.revokeUserSession("u1",
            tabletSession.getSessionId()));
        assertNull(f.nodeA.tokenService.verifyWebToken(tabletLogin.getToken()));
        assertNotNull(f.nodeB.tokenService.verifyWebToken(secondLogin.getToken()));
        assertTrue(f.nodeA.userSessionService.revokeAllUserSessions("u1"));
        assertNull(f.nodeB.tokenService.verifyWebToken(secondLogin.getToken()));
        assertTrue(f.nodeA.tokenService.listWebSessions("u1").isEmpty());

        f.authService.setCurrentUserId("u1");
        CreateApiTokenRequest tokenRequest = new CreateApiTokenRequest();
        tokenRequest.setTokenName("ci-token");
        tokenRequest.setScopeType(1);
        tokenRequest.setScopeOperates(Arrays.asList("GET", "post"));
        tokenRequest.setExpireDays(30);
        CreateApiTokenResult tokenResult = f.nodeA.apiTokenService.createToken(tokenRequest);
        assertTrue(tokenResult.getToken().startsWith("wdy_"));
        assertNotNull(tokenResult.getTokenId());
        assertTrue(tokenResult.getExpireTime() > System.currentTimeMillis());
        CallerContext apiCaller = f.nodeB.tokenDispatcher.resolve(
            bearerRequest(tokenResult.getToken()));
        assertNotNull(apiCaller);
        assertEquals(TokenType.API_TOKEN, apiCaller.getUserSession().getTokenType());
        assertEquals("u1", apiCaller.getUserSession().getUserId());
        assertTrue(apiCaller.getUserSession().getScopeOperates().contains("GET"));
        assertTrue(apiCaller.getUserSession().getScopeOperates().contains("POST"));
        assertTrue(f.nodeA.apiTokenService.revokeToken(tokenResult.getTokenId()));
        assertApiException(ErrorCode.API_TOKEN_REVOKED,
            () -> f.nodeB.tokenDispatcher.resolve(bearerRequest(tokenResult.getToken())));
        assertApiException(ErrorCode.API_TOKEN_INVALID,
            () -> f.nodeB.tokenDispatcher.resolve(bearerRequest("wdy_unknown")));
        List<ApiTokenView> tokenViews = f.nodeA.apiTokenService.getTokens();
        assertEquals(1, tokenViews.size());
        assertEquals(0, tokenViews.get(0).getStatus());

        List<String> actions = f.auditLogRepository.actions();
        assertTrue(actions.containsAll(Arrays.asList("auth.login", "auth.password.change",
            "auth.session.admin_revoke", "auth.session.admin_revoke_all")));
    }

    @Test
    void mfaLoginShouldUseOneTimeChallengeAndRejectReplay() {
        AuthFlowFixture f = fixture;
        f.bindRequest("10.0.0.8", "JUnit", null);
        f.authService.setCurrentUserId("u1");

        MfaSetupResult setup = f.nodeA.mfaService.setup();
        assertNotNull(setup.getSecret());
        assertTrue(setup.getOtpauthUri().contains(setup.getSecret()));
        long step = currentStep();
        MfaEnableRequest enableRequest = new MfaEnableRequest();
        enableRequest.setCode(f.totpService.generateCode(setup.getSecret(), step));
        assertTrue(f.nodeA.mfaService.enable(enableRequest));
        UserBO enabledUser = f.userRepository.getUserByUserId("u1");
        assertEquals(1, enabledUser.getMfaEnabled());
        assertEquals(setup.getSecret(), enabledUser.getMfaSecret());

        LoginResult challenge = f.nodeB.userService.login(loginRequest("windy", "Strong@2026"));
        assertTrue(Boolean.TRUE.equals(challenge.getMfaRequired()));
        assertNull(challenge.getToken(), "密码通过后不应直接签发会话");
        assertNotNull(challenge.getMfaToken());

        String validCode = f.totpService.generateCode(setup.getSecret(), step + 1);
        MfaLoginRequest wrongCodeRequest = new MfaLoginRequest();
        wrongCodeRequest.setMfaToken(challenge.getMfaToken());
        wrongCodeRequest.setCode(WRONG_CODE);
        assertApiException(ErrorCode.MFA_CODE_INVALID,
            () -> f.nodeA.userService.loginWithMfa(wrongCodeRequest));

        MfaLoginRequest mfaRequest = new MfaLoginRequest();
        mfaRequest.setMfaToken(challenge.getMfaToken());
        mfaRequest.setCode(validCode);
        LoginResult loginResult = f.nodeA.userService.loginWithMfa(mfaRequest);
        assertNotNull(loginResult.getToken());
        assertNotNull(loginResult.getRefreshToken());
        assertNotNull(f.nodeB.tokenService.verifyWebToken(loginResult.getToken()));
        assertEquals(step + 1, f.userRepository.getUserByUserId("u1").getMfaLastUsedStep());

        assertApiException(ErrorCode.MFA_CHALLENGE_INVALID,
            () -> f.nodeA.userService.loginWithMfa(mfaRequest));

        LoginResult secondChallenge = f.nodeB.userService.login(
            loginRequest("windy", "Strong@2026"));
        MfaLoginRequest replayCode = new MfaLoginRequest();
        replayCode.setMfaToken(secondChallenge.getMfaToken());
        replayCode.setCode(validCode);
        assertApiException(ErrorCode.MFA_CODE_INVALID,
            () -> f.nodeA.userService.loginWithMfa(replayCode));

        boolean mfaAudited = f.auditLogRepository.all().stream()
            .anyMatch(log -> "auth.login".equals(log.getAction())
                && log.getDetail() != null && log.getDetail().contains("mfa"));
        assertTrue(mfaAudited, "两步验证登录应在审计详情中标记 mfa");
    }

    @Test
    void mfaChallengeShouldBeInvalidatedAfterTooManyWrongCodes() {
        AuthFlowFixture f = fixture;
        f.bindRequest("10.0.0.8", "JUnit", null);
        f.authService.setCurrentUserId("u1");

        MfaSetupResult setup = f.nodeA.mfaService.setup();
        MfaEnableRequest enableRequest = new MfaEnableRequest();
        enableRequest.setCode(f.totpService.generateCode(setup.getSecret(), currentStep()));
        assertTrue(f.nodeA.mfaService.enable(enableRequest));
        LoginResult challenge = f.nodeA.userService.login(loginRequest("windy", "Strong@2026"));
        String mfaToken = challenge.getMfaToken();
        assertNotNull(mfaToken);

        for (int i = 0; i < 4; i++) {
            MfaLoginRequest wrong = new MfaLoginRequest();
            wrong.setMfaToken(mfaToken);
            wrong.setCode(WRONG_CODE);
            assertApiException(ErrorCode.MFA_CODE_INVALID,
                () -> f.nodeA.userService.loginWithMfa(wrong));
        }
        MfaLoginRequest lastWrong = new MfaLoginRequest();
        lastWrong.setMfaToken(mfaToken);
        lastWrong.setCode(WRONG_CODE);
        assertApiException(ErrorCode.MFA_CHALLENGE_INVALID,
            () -> f.nodeA.userService.loginWithMfa(lastWrong));

        MfaLoginRequest validAfterLocked = new MfaLoginRequest();
        validAfterLocked.setMfaToken(mfaToken);
        validAfterLocked.setCode(f.totpService.generateCode(setup.getSecret(), currentStep() + 1));
        assertApiException(ErrorCode.MFA_CHALLENGE_INVALID,
            () -> f.nodeA.userService.loginWithMfa(validAfterLocked));
    }

    @Test
    void temporaryPasswordShouldForceChangeAndExpire() {
        AuthFlowFixture f = fixture;
        f.authService.setCurrentUserId("admin");
        long before = System.currentTimeMillis();
        ResetPasswordResult reset = f.nodeA.userService.resetPassword("u1");
        assertNotNull(reset.getTemporaryPassword());
        assertEquals(16, reset.getTemporaryPassword().length());
        assertNotNull(reset.getExpireTime());
        assertTrue(reset.getExpireTime() >= before + 24L * 3600 * 1000 - 2000);
        assertEquals(1, f.userRepository.getUserByUserId("u1").getPasswordResetRequired());

        f.bindRequest("10.0.0.8", "JUnit", null);
        assertApiException(ErrorCode.USER_PASSWORD_ERROR,
            () -> f.nodeA.userService.login(loginRequest("windy", "Strong@2026")));
        LoginResult tempLogin = f.nodeB.userService.login(
            loginRequest("windy", reset.getTemporaryPassword()));
        assertNotNull(tempLogin.getToken());
        assertTrue(Boolean.TRUE.equals(tempLogin.getPasswordResetRequired()));

        f.userRepository.updatePasswordExpireTime("u1", System.currentTimeMillis() - 1000);
        assertTrue(Boolean.TRUE.equals(f.nodeB.userService.getUserView("u1").getPasswordExpired()));
        assertApiException(ErrorCode.TEMP_PASSWORD_EXPIRED,
            () -> f.nodeA.userService.login(loginRequest("windy", reset.getTemporaryPassword())));
    }

    @Test
    void forgotPasswordShouldRateLimitAcrossInstancesAndCompleteWithTemporaryPassword()
        throws Exception {
        AuthFlowFixture f = fixture;
        f.bindRequest("10.1.1.1", "JUnit", null);
        ForgotPasswordRequest first = new ForgotPasswordRequest();
        first.setUserName("windy");
        ForgotPasswordResult result = f.nodeA.passwordResetRequestService.forgotPassword(first);
        assertTrue(result.getSubmitted());
        assertTrue(result.getMessage().contains("如账号存在"));
        assertApiException(ErrorCode.FORGOT_PASSWORD_TOO_FREQUENT,
            () -> f.nodeB.passwordResetRequestService.forgotPassword(first));
        assertApiException(ErrorCode.FORGOT_PASSWORD_TOO_FREQUENT,
            () -> f.nodeA.passwordResetRequestService.forgotPassword(first));

        List<PasswordResetRequestView> pending = f.nodeB.passwordResetRequestService.listRequests(0);
        assertEquals(1, pending.size());
        String requestId = pending.get(0).getRequestId();
        assertEquals("u1", pending.get(0).getUserId());

        f.authService.setCurrentUserId("admin");
        ResetPasswordResult reset = f.nodeB.passwordResetRequestService.complete(requestId,
            "电话核实");
        assertNotNull(reset.getTemporaryPassword());
        assertTrue(f.nodeA.passwordResetRequestService.listRequests(0).isEmpty());
        assertApiException(ErrorCode.PASSWORD_RESET_REQUEST_HANDLED,
            () -> f.nodeA.passwordResetRequestService.complete(requestId, null));

        f.bindRequest("10.1.1.1", "JUnit", null);
        LoginResult login = f.nodeA.userService.login(
            loginRequest("windy", reset.getTemporaryPassword()));
        assertNotNull(login.getToken());

        f.userRepository.save(AuthFlowFixture.user("u2", "alice",
            f.passwordEncoder.encode(AuthFlowFixture.INITIAL_PASSWORD), 1, "g1"));
        f.userRepository.save(AuthFlowFixture.user("u3", "bob",
            f.passwordEncoder.encode(AuthFlowFixture.INITIAL_PASSWORD), 1, "g1"));
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger throttled = new AtomicInteger();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        String[] names = {"alice", "bob"};
        for (int i = 0; i < 2; i++) {
            final int index = i;
            executor.execute(() -> {
                try {
                    MockHttpServletRequest request = new MockHttpServletRequest();
                    request.addHeader("X-Forwarded-For", "10.2.2.2");
                    RequestContextHolder.setRequestAttributes(
                        new ServletRequestAttributes(request));
                    start.await();
                    AuthFlowFixture.Node node = index == 0 ? f.nodeA : f.nodeB;
                    ForgotPasswordRequest requestBody = new ForgotPasswordRequest();
                    requestBody.setUserName(names[index]);
                    node.passwordResetRequestService.forgotPassword(requestBody);
                    success.incrementAndGet();
                } catch (ApiException e) {
                    if (ErrorCode.FORGOT_PASSWORD_TOO_FREQUENT.getCode().equals(e.getCode())) {
                        throttled.incrementAndGet();
                    } else {
                        errors.add(e);
                    }
                } catch (Throwable t) {
                    errors.add(t);
                } finally {
                    RequestContextHolder.resetRequestAttributes();
                }
            });
        }
        start.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        assertTrue(errors.isEmpty(), "不应出现非预期异常: " + errors);
        assertEquals(1, success.get(), "同 IP 并发提交仅允许成功一次");
        assertEquals(1, throttled.get());
        assertEquals(1, f.passwordResetRequestRepository.queryRequests(0).size());
    }

    @Test
    void concurrentLoginFailuresShouldLockAccountAcrossInstancesWithDatabaseFallback()
        throws Exception {
        AuthFlowFixture f = fixture;
        int threads = 5;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger locked = new AtomicInteger();
        AtomicInteger passwordErrors = new AtomicInteger();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        for (int i = 0; i < threads; i++) {
            final AuthFlowFixture.Node node = i % 2 == 0 ? f.nodeA : f.nodeB;
            executor.execute(() -> {
                try {
                    start.await();
                    node.userService.login(loginRequest("windy", "Wrong@2026"));
                    errors.add(new AssertionError("错误密码登录不应成功"));
                } catch (ApiException e) {
                    if (ErrorCode.USER_ACCOUNT_LOCKED.getCode().equals(e.getCode())) {
                        locked.incrementAndGet();
                    } else if (ErrorCode.USER_PASSWORD_ERROR.getCode().equals(e.getCode())) {
                        passwordErrors.incrementAndGet();
                    } else {
                        errors.add(e);
                    }
                } catch (Throwable t) {
                    errors.add(t);
                }
            });
        }
        start.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(15, TimeUnit.SECONDS));
        assertTrue(errors.isEmpty(), "不应出现非预期异常: " + errors);
        assertTrue(locked.get() >= 1, "达到失败阈值应触发账号锁定");
        assertEquals(threads, locked.get() + passwordErrors.get());

        assertTrue(f.nodeA.loginAttemptService.isLocked("windy"));
        assertTrue(f.nodeB.loginAttemptService.isLocked("windy"));
        assertNotNull(f.userRepository.getUserByUserId("u1").getLockUntil(), "锁定状态应落库");
        assertTrue(Boolean.TRUE.equals(f.nodeA.userService.getUserView("u1").getLocked()));
        assertApiException(ErrorCode.USER_ACCOUNT_LOCKED,
            () -> f.nodeA.userService.login(loginRequest("windy", "Strong@2026")));

        f.cacheClient.delete("login:lock:windy");
        assertTrue(f.nodeB.loginAttemptService.isLocked("windy"),
            "缓存丢失后应从数据库恢复锁定状态");
        assertTrue(Boolean.TRUE.equals(f.nodeA.userService.getUserView("u1").getLocked()));

        f.authService.setCurrentUserId("admin");
        assertTrue(f.nodeA.userService.unlockAccount("u1"));
        assertNull(f.userRepository.getUserByUserId("u1").getLockUntil());
        assertFalse(f.nodeB.loginAttemptService.isLocked("windy"));
        f.bindRequest("10.0.0.8", "JUnit", null);
        LoginResult login = f.nodeB.userService.login(loginRequest("windy", "Strong@2026"));
        assertNotNull(login.getToken());
        List<String> actions = f.auditLogRepository.actions();
        assertTrue(actions.contains("auth.login.locked"));
        assertTrue(actions.contains("user.unlock"));
    }

    @Test
    void concurrentRefreshShouldSucceedOnceAcrossInstances() throws Exception {
        AuthFlowFixture f = fixture;
        f.bindRequest("10.0.0.8", "JUnit", null);
        LoginResult login = f.nodeA.userService.login(loginRequest("windy", "Strong@2026"));
        int threads = 8;
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger success = new AtomicInteger();
        AtomicInteger invalid = new AtomicInteger();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        AtomicReference<String> newToken = new AtomicReference<>();
        for (int i = 0; i < threads; i++) {
            final AuthFlowFixture.Node node = i % 2 == 0 ? f.nodeA : f.nodeB;
            executor.execute(() -> {
                try {
                    start.await();
                    LoginResult result = node.userService.refreshToken(login.getRefreshToken());
                    newToken.set(result.getToken());
                    success.incrementAndGet();
                } catch (ApiException e) {
                    if (ErrorCode.USER_SESSION_REFRESH_INVALID.getCode().equals(e.getCode())) {
                        invalid.incrementAndGet();
                    } else {
                        errors.add(e);
                    }
                } catch (Throwable t) {
                    errors.add(t);
                }
            });
        }
        start.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
        assertTrue(errors.isEmpty(), "不应出现非预期异常: " + errors);
        assertEquals(1, success.get(), "同一刷新凭证并发使用只能成功一次");
        assertEquals(threads - 1, invalid.get());
        assertNotNull(f.nodeA.tokenService.verifyWebToken(newToken.get()));
        assertNotNull(f.nodeB.tokenService.verifyWebToken(newToken.get()));
    }

    @Test
    void reauthShouldRejectMissingOrWrongPasswordAndUnsupportedAccounts() {
        AuthFlowFixture f = fixture;
        f.userRepository.save(AuthFlowFixture.user("u9", "sso-user", null, 1, "g1"));
        AuthFlowFixture.setSession(new UserSession(f.userRepository.getUserByUserId("u1")));
        f.bindRequest("10.0.0.8", "JUnit", null);
        assertApiException(ErrorCode.REAUTH_REQUIRED, () -> f.nodeA.reauthService.requireReauth());
        f.bindRequest("10.0.0.8", "JUnit",
            Collections.singletonMap(Constants.REAUTH_PASSWORD_HEADER, "Wrong@2026"));
        assertApiException(ErrorCode.REAUTH_PASSWORD_ERROR,
            () -> f.nodeA.reauthService.requireReauth());
        f.bindRequest("10.0.0.8", "JUnit",
            Collections.singletonMap(Constants.REAUTH_PASSWORD_HEADER, "Strong@2026"));
        assertDoesNotThrow(() -> f.nodeA.reauthService.requireReauth());

        AuthFlowFixture.setSession(new UserSession(f.userRepository.getUserByUserId("u9")));
        assertApiException(ErrorCode.REAUTH_NOT_SUPPORTED,
            () -> f.nodeB.reauthService.requireReauth());
        SecurityContextHolder.clearContext();
        assertApiException(ErrorCode.USER_TOKEN_INVALID,
            () -> f.nodeB.reauthService.requireReauth());
    }

    @Test
    void localLoginShouldBeDisabledWhenSsoOnlyEnabled() {
        AuthFlowFixture f = fixture;
        f.securityProperties.getLogin().setSsoOnly(true);
        f.bindRequest("10.0.0.8", "JUnit", null);
        assertApiException(ErrorCode.USER_LOCAL_LOGIN_DISABLED,
            () -> f.nodeA.userService.login(loginRequest("windy", "Strong@2026")));

        f.securityProperties.getLogin().setSsoOnly(false);
        LoginResult login = f.nodeA.userService.login(loginRequest("windy", "Strong@2026"));
        assertNotNull(login.getToken());
    }

    private static long currentStep() {
        return System.currentTimeMillis() / 1000L / 30L;
    }

    private static LoginRequest loginRequest(String userName, String password) {
        LoginRequest request = new LoginRequest();
        request.setUserName(userName);
        request.setPassword(password);
        return request;
    }

    private static MockHttpServletRequest bearerRequest(String token) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(Constants.AUTHORIZATION_KEY, Constants.TOKEN_PREFIX + token);
        return request;
    }

    private static void assertApiException(ErrorCode expected, Executable action) {
        ApiException exception = assertThrows(ApiException.class, action);
        assertEquals(expected.getCode(), exception.getCode());
    }
}
