package com.zj.auth.rest;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.entity.UserSession;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.provider.IdentityProviderRegistry;
import com.zj.auth.provider.cas.CasIdentityProvider;
import com.zj.auth.provider.oidc.OidcIdentityProvider;
import com.zj.auth.token.TokenService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginResult;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.SsoExchangeRequest;
import com.zj.contract.interaction.auth.SsoProviderInfo;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import javax.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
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
 * @author guyuelan
 */
@Slf4j
@RestController
@RequestMapping("/v1/devops/sso")
public class SsoRest {

    private static final long STATE_EXPIRE_MINUTES = 5;

    private static final long EXCHANGE_CODE_EXPIRE_SECONDS = 60;

    private final SsoProperties ssoProperties;

    private final IdentityProviderRegistry identityProviderRegistry;

    private final OidcIdentityProvider oidcIdentityProvider;

    private final CasIdentityProvider casIdentityProvider;

    private final TokenService tokenService;

    private final Cache<String, SsoState> stateCache = CacheBuilder.newBuilder()
        .expireAfterWrite(STATE_EXPIRE_MINUTES, TimeUnit.MINUTES)
        .build();

    private final Cache<String, LoginResult> exchangeCodeCache = CacheBuilder.newBuilder()
        .expireAfterWrite(EXCHANGE_CODE_EXPIRE_SECONDS, TimeUnit.SECONDS)
        .build();

    public SsoRest(SsoProperties ssoProperties, IdentityProviderRegistry identityProviderRegistry,
        OidcIdentityProvider oidcIdentityProvider, CasIdentityProvider casIdentityProvider,
        TokenService tokenService) {
        this.ssoProperties = ssoProperties;
        this.identityProviderRegistry = identityProviderRegistry;
        this.oidcIdentityProvider = oidcIdentityProvider;
        this.casIdentityProvider = casIdentityProvider;
        this.tokenService = tokenService;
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
     * 生成 state 后跳转到认证中心。
     */
    @GetMapping("/{providerId}/authorize")
    public void authorize(@PathVariable("providerId") String providerId,
        HttpServletResponse response) throws IOException {
        SsoProviderConfig provider = ssoProperties.getProvider(providerId);
        String state = UUID.randomUUID().toString().replace("-", "");
        String nonce = UUID.randomUUID().toString().replace("-", "");
        stateCache.put(state, new SsoState(providerId, nonce));
        response.sendRedirect(buildAuthorizeUrl(provider, state, nonce));
    }

    /**
     * 认证中心回调：校验 state → 认证 → 签发 Windy token → 生成一次性 code 跳转前端。
     */
    @GetMapping("/{providerId}/callback")
    public void callback(@PathVariable("providerId") String providerId,
        @RequestParam(value = "code", required = false) String code,
        @RequestParam(value = "ticket", required = false) String ticket,
        @RequestParam(value = "state", required = false) String state,
        HttpServletResponse response) throws IOException {
        SsoProviderConfig provider = ssoProperties.getProvider(providerId);
        SsoState ssoState = validateState(provider, state);
        IdentityProvider identityProvider = identityProviderRegistry.getProvider(provider.getType());
        LoginRequest loginRequest = buildCallbackRequest(provider, code, ticket, ssoState);
        UserBO user = identityProvider.authenticate(loginRequest);
        checkUserStatus(user);

        UserSession userSession = new UserSession(user);
        userSession.setLoginType(provider.getType());
        LoginResult loginResult = tokenService.createWebSessionToken(userSession);
        String exchangeCode = UUID.randomUUID().toString().replace("-", "");
        exchangeCodeCache.put(exchangeCode, loginResult);
        response.sendRedirect(buildFrontendRedirect(exchangeCode));
    }

    /**
     * 一次性 code 换取登录结果。
     */
    @PostMapping("/exchange")
    public ResponseMeta<LoginResult> exchange(@RequestBody SsoExchangeRequest exchangeRequest) {
        if (Objects.isNull(exchangeRequest) || StringUtils.isBlank(exchangeRequest.getCode())) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        LoginResult loginResult = exchangeCodeCache.getIfPresent(exchangeRequest.getCode());
        if (Objects.isNull(loginResult)) {
            log.info("sso exchange code is invalid or expired");
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        exchangeCodeCache.invalidate(exchangeRequest.getCode());
        return new ResponseMeta<>(ErrorCode.SUCCESS, loginResult);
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

    private SsoState validateState(SsoProviderConfig provider, String state) {
        SsoState ssoState = StringUtils.isBlank(state) ? null : stateCache.getIfPresent(state);
        if (Objects.isNull(ssoState)) {
            // CAS 默认不回传 state，仅在携带时校验
            if (Objects.equals(LoginType.CAS, provider.getType())) {
                return null;
            }
            log.info("sso state is invalid or expired, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        stateCache.invalidate(state);
        if (!Objects.equals(provider.getProviderId(), ssoState.providerId)) {
            log.info("sso state provider mismatch, expect={} actual={}", provider.getProviderId(),
                ssoState.providerId);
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
            params.put("nonce", ssoState.nonce);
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
        return callbackUrl + separator + "code=" + exchangeCode;
    }

    private static class SsoState {

        private final String providerId;

        private final String nonce;

        private SsoState(String providerId, String nonce) {
            this.providerId = providerId;
            this.nonce = nonce;
        }
    }
}
