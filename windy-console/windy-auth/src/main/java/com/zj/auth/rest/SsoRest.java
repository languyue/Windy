package com.zj.auth.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.audit.ClientRequestInfo;
import com.zj.auth.cache.CacheClient;
import com.zj.auth.config.SecurityProperties;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.entity.PendingSsoLogin;
import com.zj.auth.entity.SsoState;
import com.zj.auth.entity.UserSession;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.provider.cas.CasIdentityProvider;
import com.zj.auth.provider.oidc.OidcIdentityProvider;
import com.zj.auth.token.TokenService;
import com.zj.contract.interaction.auth.LoginOptionsView;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.SsoExchangeRequest;
import com.zj.contract.interaction.auth.SsoProviderInfo;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.CommonException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IUserCommandRepository;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Collectors;
import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * SSO 登录入口。
 *
 * <p>回调后不在 URL 中直接携带 Windy token，而是生成 60 秒有效的一次性 code，
 * 由前端回调页调用 exchange 接口换取登录结果，避免 token 出现在浏览器历史中。</p>
 *
 * <p>登录流程使用 state + 浏览器绑定 Cookie 防御登录 CSRF：授权跳转时下发
 * HttpOnly Cookie，回调时校验 Cookie 中的 state/密钥与缓存中的一次性 state 一致并原子消费。</p>
 *
 * @author guyuelan
 */
@Slf4j
@RestController
@RequestMapping("/v1/devops/sso")
public class SsoRest {

    private static final String STATE_KEY_PREFIX = "sso:state:";

    private static final String EXCHANGE_KEY_PREFIX = "sso:exchange:";

    private static final long STATE_EXPIRE_SECONDS = 300;

    private static final long EXCHANGE_CODE_EXPIRE_SECONDS = 60;

    private static final String BIND_COOKIE_NAME = "WINDY_SSO_BIND";

    private static final String BIND_COOKIE_PATH = "/v1/devops/sso";

    private static final String ACTOR_USER = "USER";

    private final SsoProperties ssoProperties;

    private final IdentityProviderRegistry identityProviderRegistry;

    private final OidcIdentityProvider oidcIdentityProvider;

    private final CasIdentityProvider casIdentityProvider;

    private final TokenService tokenService;

    private final CacheClient cacheClient;

    private final AuditService auditService;

    private final IUserCommandRepository userRepository;

    private final SecurityProperties securityProperties;

    public SsoRest(SsoProperties ssoProperties, IdentityProviderRegistry identityProviderRegistry,
        OidcIdentityProvider oidcIdentityProvider, CasIdentityProvider casIdentityProvider,
        TokenService tokenService, CacheClient cacheClient, AuditService auditService) {
        this(ssoProperties, identityProviderRegistry, oidcIdentityProvider, casIdentityProvider,
            tokenService, cacheClient, auditService, null, new SecurityProperties());
    }

    @Autowired
    public SsoRest(SsoProperties ssoProperties, IdentityProviderRegistry identityProviderRegistry,
        OidcIdentityProvider oidcIdentityProvider, CasIdentityProvider casIdentityProvider,
        TokenService tokenService, CacheClient cacheClient, AuditService auditService,
        IUserCommandRepository userRepository, SecurityProperties securityProperties) {
        this.ssoProperties = ssoProperties;
        this.identityProviderRegistry = identityProviderRegistry;
        this.oidcIdentityProvider = oidcIdentityProvider;
        this.casIdentityProvider = casIdentityProvider;
        this.tokenService = tokenService;
        this.cacheClient = cacheClient;
        this.auditService = auditService;
        this.userRepository = userRepository;
        this.securityProperties = Objects.isNull(securityProperties)
            ? new SecurityProperties() : securityProperties;
    }

    /**
     * 登录页是否开放本地账号密码登录（「仅 SSO 登录」开关关闭时开放）。
     */
    @GetMapping("/login-options")
    public ResponseMeta<LoginOptionsView> getLoginOptions() {
        boolean localLoginEnabled = !securityProperties.getLogin().isSsoOnly();
        return new ResponseMeta<>(ErrorCode.SUCCESS, new LoginOptionsView(localLoginEnabled));
    }

    /**
     * 登录页渲染 SSO 按钮所需的提供商列表。
     */
    @GetMapping("/providers")
    public ResponseMeta<List<SsoProviderInfo>> getProviders() {
        List<SsoProviderInfo> providers = ssoProperties.getEnabledProviders().stream()
            .map(provider -> new SsoProviderInfo(provider.getProviderId(),
                provider.getProviderName(), provider.getType()))
            .collect(Collectors.toList());
        return new ResponseMeta<>(ErrorCode.SUCCESS, providers);
    }

    /**
     * 生成 state 与浏览器绑定 Cookie 后跳转到认证中心。
     */
    @GetMapping("/{providerId}/authorize")
    public void authorize(@PathVariable("providerId") String providerId,
        HttpServletRequest request, HttpServletResponse response) throws IOException {
        SsoProviderConfig provider = ssoProperties.getProvider(providerId);
        String state = randomToken();
        String nonce = randomToken();
        String bindSecret = randomToken();
        String authorizeUrl = buildAuthorizeUrl(provider, state, nonce);

        SsoState ssoState = new SsoState();
        ssoState.setProviderId(provider.getProviderId());
        ssoState.setNonce(nonce);
        ssoState.setBindSecret(bindSecret);
        ssoState.setCreateTime(System.currentTimeMillis());
        cacheClient.set(STATE_KEY_PREFIX + state, ssoState, STATE_EXPIRE_SECONDS);
        writeBindCookie(request, response, state + "." + bindSecret);
        response.sendRedirect(authorizeUrl);
    }

    /**
     * 认证中心回调：校验 state 与 Cookie 绑定 → 认证 → 缓存待完成登录信息 → 生成一次性 code 跳转前端。
     *
     * <p>回调阶段不创建会话也不记录登录成功，避免回调被预加载或前端未完成交换时提前产生可用会话；
     * 真正的会话创建放在调用 exchange 换取登录结果时执行。</p>
     */
    @GetMapping("/{providerId}/callback")
    public void callback(@PathVariable("providerId") String providerId,
        @RequestParam(value = "code", required = false) String code,
        @RequestParam(value = "ticket", required = false) String ticket,
        @RequestParam(value = "state", required = false) String state,
        @RequestParam(value = "error", required = false) String error,
        @RequestParam(value = "error_description", required = false) String errorDescription,
        HttpServletRequest request, HttpServletResponse response) throws IOException {
        SsoProviderConfig provider;
        try {
            provider = ssoProperties.getProvider(providerId);
        } catch (ApiException e) {
            redirectError(response, e.getCode(), e.getMsg());
            return;
        }
        if (StringUtils.isNotBlank(error)) {
            clearBindCookie(request, response);
            String message = StringUtils.isBlank(errorDescription)
                ? error : error + ": " + errorDescription;
            recordSsoFailure(provider, ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(), message);
            redirectError(response, ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(),
                ErrorCode.SSO_AUTHENTICATE_ERROR.getMessage());
            return;
        }
        try {
            SsoState ssoState = validateAndConsumeState(provider, state, request);
            clearBindCookie(request, response);
            IdentityProvider identityProvider = identityProviderRegistry.getProvider(
                provider.getType());
            LoginRequest loginRequest = buildCallbackRequest(provider, code, ticket, ssoState);
            UserBO user = identityProvider.authenticate(loginRequest);
            checkUserStatus(user);

            PendingSsoLogin pending = new PendingSsoLogin();
            pending.setUserId(user.getUserId());
            pending.setUserName(user.getUserName());
            pending.setNickName(user.getNickName());
            pending.setGroupId(user.getGroupId());
            pending.setStatus(user.getStatus());
            pending.setPasswordResetRequired(user.getPasswordResetRequired());
            pending.setLoginType(provider.getType());
            pending.setProviderId(provider.getProviderId());
            pending.setLoginIp(ClientRequestInfo.getClientIp(request));
            pending.setUserAgent(ClientRequestInfo.getUserAgent(request));
            pending.setRememberMe(Boolean.FALSE);
            pending.setCreateTime(System.currentTimeMillis());
            String exchangeCode = randomToken();
            cacheClient.set(EXCHANGE_KEY_PREFIX + exchangeCode, pending,
                EXCHANGE_CODE_EXPIRE_SECONDS);
            response.sendRedirect(buildFrontendRedirect(exchangeCode));
        } catch (CommonException e) {
            clearBindCookie(request, response);
            recordSsoFailure(provider, e.getCode(), e.getMsg());
            redirectError(response, e.getCode(), e.getMsg());
        } catch (Exception e) {
            log.error("sso callback error, provider={}", providerId, e);
            clearBindCookie(request, response);
            recordSsoFailure(provider, ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(),
                ErrorCode.SSO_AUTHENTICATE_ERROR.getMessage());
            redirectError(response, ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(),
                ErrorCode.SSO_AUTHENTICATE_ERROR.getMessage());
        }
    }

    /**
     * 一次性 code 换取登录结果：消费待完成登录信息后读取最新用户状态并创建 Web 会话。
     */
    @PostMapping("/exchange")
    public ResponseMeta<LoginResult> exchange(@RequestBody SsoExchangeRequest exchangeRequest) {
        if (Objects.isNull(exchangeRequest) || StringUtils.isBlank(exchangeRequest.getCode())) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String code = exchangeRequest.getCode().trim();
        PendingSsoLogin pending = cacheClient.getAndDelete(EXCHANGE_KEY_PREFIX + code,
            PendingSsoLogin.class);
        if (Objects.isNull(pending) || StringUtils.isBlank(pending.getUserId())) {
            log.info("sso exchange code is invalid or expired");
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        try {
            if (Objects.isNull(userRepository)) {
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            UserBO user = userRepository.getUserByUserId(pending.getUserId());
            if (Objects.isNull(user)) {
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            checkUserStatus(user);
            UserSession userSession = new UserSession(user);
            userSession.setLoginType(pending.getLoginType());
            userSession.setLoginIp(pending.getLoginIp());
            userSession.setUserAgent(pending.getUserAgent());
            userSession.setRememberMe(Boolean.TRUE.equals(pending.getRememberMe()));
            LoginResult loginResult = tokenService.createWebSessionToken(userSession);
            recordLoginSuccess(user, pending.getLoginIp());
            recordSsoSuccess(pending.getProviderId(), pending.getLoginType(), user,
                pending.getLoginIp());
            return new ResponseMeta<>(ErrorCode.SUCCESS, loginResult);
        } catch (CommonException e) {
            recordSsoFailure(pending.getProviderId(), pending.getLoginType(), e.getCode(),
                e.getMsg());
            throw e;
        } catch (Exception e) {
            log.error("sso exchange error, provider={}", pending.getProviderId(), e);
            recordSsoFailure(pending.getProviderId(), pending.getLoginType(),
                ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(),
                ErrorCode.SSO_AUTHENTICATE_ERROR.getMessage());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private String buildAuthorizeUrl(SsoProviderConfig provider, String state, String nonce) {
        if (Objects.equals(LoginType.OIDC, provider.getType())) {
            return oidcIdentityProvider.buildAuthorizeUrl(provider, state, nonce);
        }
        if (Objects.equals(LoginType.CAS, provider.getType())) {
            return casIdentityProvider.buildLoginUrl(provider);
        }
        throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
    }

    /**
     * 校验回调中的 state 与绑定 Cookie，并原子消费一次性 state，防止登录 CSRF 与重放。
     */
    private SsoState validateAndConsumeState(SsoProviderConfig provider, String stateParam,
        HttpServletRequest request) {
        String cookieValue = getCookie(request, BIND_COOKIE_NAME);
        if (StringUtils.isBlank(cookieValue)) {
            log.info("sso bind cookie is missing, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        int separator = cookieValue.indexOf('.');
        if (separator <= 0 || separator >= cookieValue.length() - 1) {
            log.info("sso bind cookie is malformed, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String cookieState = cookieValue.substring(0, separator);
        String cookieSecret = cookieValue.substring(separator + 1);
        if (StringUtils.isBlank(stateParam)) {
            if (Objects.equals(LoginType.OIDC, provider.getType())) {
                log.info("sso state is missing, provider={}", provider.getProviderId());
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
        } else if (!constantTimeEquals(stateParam, cookieState)) {
            log.info("sso state does not match bind cookie, provider={}",
                provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        SsoState ssoState = cacheClient.getAndDelete(STATE_KEY_PREFIX + cookieState,
            SsoState.class);
        if (Objects.isNull(ssoState)) {
            log.info("sso state is invalid, expired or replayed, provider={}",
                provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (!Objects.equals(provider.getProviderId(), ssoState.getProviderId())) {
            log.info("sso state provider mismatch, expect={} actual={}", provider.getProviderId(),
                ssoState.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (!constantTimeEquals(cookieSecret, ssoState.getBindSecret())) {
            log.info("sso bind cookie secret mismatch, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        return ssoState;
    }

    private LoginRequest buildCallbackRequest(SsoProviderConfig provider, String code, String ticket,
        SsoState ssoState) {
        LoginRequest loginRequest = new LoginRequest();
        loginRequest.setLoginType(provider.getType());
        loginRequest.setProviderId(provider.getProviderId());
        Map<String, String> params = new HashMap<>();
        if (StringUtils.isNotBlank(code)) {
            params.put("code", code);
        }
        if (StringUtils.isNotBlank(ticket)) {
            params.put("ticket", ticket);
        }
        if (Objects.nonNull(ssoState)) {
            params.put("nonce", ssoState.getNonce());
        }
        loginRequest.setParams(params);
        return loginRequest;
    }

    private void checkUserStatus(UserBO user) {
        if (Objects.equals(UserStatus.DISABLE.getType(), user.getStatus())) {
            log.info("sso user was blocked, userId={}", user.getUserId());
            throw new ApiException(ErrorCode.USER_WAS_BLOCKED);
        }
    }

    private String buildFrontendRedirect(String exchangeCode) {
        String callbackUrl = ssoProperties.getFrontendCallbackUrl();
        String separator = callbackUrl.contains("?") ? "&" : "?";
        return callbackUrl + separator + "code=" + urlEncode(exchangeCode);
    }

    private void redirectError(HttpServletResponse response, String errorCode, String message)
        throws IOException {
        String callbackUrl = ssoProperties.getFrontendCallbackUrl();
        String separator = callbackUrl.contains("?") ? "&" : "?";
        String code = StringUtils.isBlank(errorCode) ? ErrorCode.SSO_AUTHENTICATE_ERROR.getCode()
            : errorCode;
        String errorMessage = StringUtils.isBlank(message)
            ? ErrorCode.SSO_AUTHENTICATE_ERROR.getMessage() : message;
        response.sendRedirect(callbackUrl + separator + "error=" + urlEncode(code)
            + "&message=" + urlEncode(errorMessage));
    }

    private void recordLoginSuccess(UserBO user, String loginIp) {
        if (Objects.isNull(userRepository) || Objects.isNull(user)) {
            return;
        }
        try {
            userRepository.updateLoginSuccess(user.getUserId(), loginIp,
                System.currentTimeMillis());
        } catch (Exception e) {
            log.warn("record sso login success info failed, userId={}", user.getUserId(), e);
        }
    }

    private void recordSsoSuccess(String providerId, LoginType providerType, UserBO user,
        String loginIp) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("providerId", providerId);
        detail.put("providerType", Objects.isNull(providerType) ? null : providerType.name());
        detail.put("loginIp", loginIp);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.sso.login")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.LOW)
            .setActorId(user.getUserId())
            .setActorName(user.getUserName())
            .setActorType(ACTOR_USER)
            .setTargetType("USER")
            .setTargetId(user.getUserId())
            .setTargetName(user.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
    }

    private void recordSsoFailure(SsoProviderConfig provider, String errorCode,
        String errorMessage) {
        recordSsoFailure(provider.getProviderId(), provider.getType(), errorCode, errorMessage);
    }

    private void recordSsoFailure(String providerId, LoginType providerType, String errorCode,
        String errorMessage) {
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("providerId", providerId);
        detail.put("providerType", Objects.isNull(providerType) ? null : providerType.name());
        detail.put("reason", ClientRequestInfo.truncate(errorMessage, 255));
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.sso.login")
            .setOutcome(AuditOutcome.FAILURE)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType("USER")
            .setErrorCode(errorCode)
            .setErrorMessage(errorMessage)
            .setDetail(auditService.serializeDetail(detail)));
    }

    private String getCookie(HttpServletRequest request, String name) {
        Cookie[] cookies = request.getCookies();
        if (Objects.isNull(cookies)) {
            return null;
        }
        for (Cookie cookie : cookies) {
            if (Objects.equals(name, cookie.getName())) {
                return cookie.getValue();
            }
        }
        return null;
    }

    private void writeBindCookie(HttpServletRequest request, HttpServletResponse response,
        String value) {
        StringBuilder cookie = new StringBuilder();
        cookie.append(BIND_COOKIE_NAME).append('=').append(value)
            .append("; Path=").append(BIND_COOKIE_PATH)
            .append("; Max-Age=").append(STATE_EXPIRE_SECONDS)
            .append("; HttpOnly; SameSite=Lax");
        if (request.isSecure()) {
            cookie.append("; Secure");
        }
        response.addHeader("Set-Cookie", cookie.toString());
    }

    private void clearBindCookie(HttpServletRequest request, HttpServletResponse response) {
        StringBuilder cookie = new StringBuilder();
        cookie.append(BIND_COOKIE_NAME).append('=')
            .append("; Path=").append(BIND_COOKIE_PATH)
            .append("; Max-Age=0; HttpOnly; SameSite=Lax");
        if (request.isSecure()) {
            cookie.append("; Secure");
        }
        response.addHeader("Set-Cookie", cookie.toString());
    }

    private boolean constantTimeEquals(String value, String otherValue) {
        if (Objects.isNull(value) || Objects.isNull(otherValue)) {
            return false;
        }
        return MessageDigest.isEqual(value.getBytes(StandardCharsets.UTF_8),
            otherValue.getBytes(StandardCharsets.UTF_8));
    }

    private String randomToken() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    private String urlEncode(String value) {
        if (Objects.isNull(value)) {
            return "";
        }
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }
}
