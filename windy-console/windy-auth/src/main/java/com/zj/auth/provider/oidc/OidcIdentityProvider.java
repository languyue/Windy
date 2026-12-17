package com.zj.auth.provider.oidc;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * OIDC 授权码登录。
 *
 * <p>自行实现授权码流程而不启用 oauth2Login 过滤器，避免与无状态 JWT 过滤链冲突。
 * 发现文档与 JWKS 按 issuer 缓存，减少认证中心压力。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class OidcIdentityProvider implements IdentityProvider {

    private static final long METADATA_CACHE_MILLIS = 10 * 60 * 1000L;

    private static final long JWKS_CACHE_MILLIS = 10 * 60 * 1000L;

    private static final String CLAIM_SUB = "sub";

    private static final String CLAIM_NONCE = "nonce";

    private static final String CLAIM_EMAIL = "email";

    private static final String CLAIM_PREFERRED_USERNAME = "preferred_username";

    private static final String CLAIM_NAME = "name";

    private final SsoProperties ssoProperties;

    private final UserBindingService userBindingService;

    private final RestTemplate restTemplate = new RestTemplate();

    private final Map<String, OidcProviderMetadata> metadataCache = new ConcurrentHashMap<>();

    private final Map<String, CachedJwks> jwksCache = new ConcurrentHashMap<>();

    public OidcIdentityProvider(SsoProperties ssoProperties, UserBindingService userBindingService) {
        this.ssoProperties = ssoProperties;
        this.userBindingService = userBindingService;
    }

    @Override
    public LoginType type() {
        return LoginType.OIDC;
    }

    /**
     * 生成 IdP 授权页跳转地址。
     */
    public String buildAuthorizeUrl(SsoProviderConfig provider, String state, String nonce) {
        OidcProviderMetadata metadata = discover(provider.getIssuerUri());
        return UriComponentsBuilder.fromHttpUrl(metadata.getAuthorizationEndpoint())
            .queryParam("response_type", "code")
            .queryParam("client_id", provider.getClientId())
            .queryParam("redirect_uri", provider.getRedirectUri())
            .queryParam("scope", provider.getScopes())
            .queryParam("state", state)
            .queryParam("nonce", nonce)
            .build()
            .toUriString();
    }

    @Override
    public UserBO authenticate(LoginRequest request) {
        SsoProviderConfig provider = ssoProperties.getProvider(request.getProviderId());
        if (!Objects.equals(LoginType.OIDC, provider.getType())) {
            throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
        }
        String code = getParam(request, "code");
        String nonce = getParam(request, "nonce");
        if (StringUtils.isBlank(code)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }

        try {
            OidcProviderMetadata metadata = discover(provider.getIssuerUri());
            String idToken = exchangeIdToken(provider, metadata, code);
            JWTClaimsSet claims = verifyIdToken(provider, metadata, idToken, nonce);
            String externalId = claims.getStringClaim(CLAIM_SUB);
            String userName = resolveUserName(provider, claims);
            String displayName = resolveDisplayName(provider, claims, userName);
            return userBindingService.resolveUser(provider, externalId, userName, displayName);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("oidc authenticate error, provider={}", provider.getProviderId(), e);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private String exchangeIdToken(SsoProviderConfig provider, OidcProviderMetadata metadata,
        String code) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "authorization_code");
        form.add("code", code);
        form.add("redirect_uri", provider.getRedirectUri());
        form.add("client_id", provider.getClientId());
        form.add("client_secret", provider.getClientSecret());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_FORM_URLENCODED);
        HttpEntity<MultiValueMap<String, String>> requestEntity = new HttpEntity<>(form, headers);
        ResponseEntity<Map> response = restTemplate.postForEntity(metadata.getTokenEndpoint(),
            requestEntity, Map.class);
        Map body = response.getBody();
        Object idToken = Objects.isNull(body) ? null : body.get("id_token");
        if (Objects.isNull(idToken)) {
            log.info("oidc token response does not contain id_token, provider={}",
                provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        return String.valueOf(idToken);
    }

    private JWTClaimsSet verifyIdToken(SsoProviderConfig provider, OidcProviderMetadata metadata,
        String idToken, String nonce) throws Exception {
        SignedJWT signedJWT = SignedJWT.parse(idToken);
        if (!verifySignature(provider, metadata, signedJWT)) {
            log.info("oidc id_token signature verify failed, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }

        JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
        if (StringUtils.isNotBlank(metadata.getIssuer())
            && !Objects.equals(metadata.getIssuer(), claims.getIssuer())) {
            log.info("oidc id_token issuer mismatch, expect={} actual={}", metadata.getIssuer(),
                claims.getIssuer());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        List<String> audience = claims.getAudience();
        if (Objects.isNull(audience) || !audience.contains(provider.getClientId())) {
            log.info("oidc id_token audience mismatch, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        Date expirationTime = claims.getExpirationTime();
        if (Objects.isNull(expirationTime) || expirationTime.before(new Date())) {
            log.info("oidc id_token is expired, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (StringUtils.isNotBlank(nonce)
            && !Objects.equals(nonce, claims.getStringClaim(CLAIM_NONCE))) {
            log.info("oidc id_token nonce mismatch, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        return claims;
    }

    private boolean verifySignature(SsoProviderConfig provider, OidcProviderMetadata metadata,
        SignedJWT signedJWT) throws Exception {
        JWSVerifier verifier = buildVerifier(provider, metadata, signedJWT);
        if (verifier == null) {
            return false;
        }
        if (signedJWT.verify(verifier)) {
            return true;
        }
        //密钥可能轮换，刷新一次 JWKS 后重试
        jwksCache.remove(metadata.getJwksUri());
        JWSVerifier refreshedVerifier = buildVerifier(provider, metadata, signedJWT);
        return Objects.nonNull(refreshedVerifier) && signedJWT.verify(refreshedVerifier);
    }

    private JWSVerifier buildVerifier(SsoProviderConfig provider, OidcProviderMetadata metadata,
        SignedJWT signedJWT) throws Exception {
        if (JWSAlgorithm.HS256.equals(signedJWT.getHeader().getAlgorithm())) {
            if (StringUtils.isBlank(provider.getClientSecret())) {
                return null;
            }
            return new MACVerifier(provider.getClientSecret().getBytes(StandardCharsets.UTF_8));
        }

        JWKSet jwkSet = loadJwks(metadata.getJwksUri());
        String keyId = signedJWT.getHeader().getKeyID();
        JWK jwk = StringUtils.isBlank(keyId) ? firstRsaKey(jwkSet) : jwkSet.getKeyByKeyId(keyId);
        if (Objects.isNull(jwk) || !(jwk instanceof RSAKey)) {
            return null;
        }
        return new RSASSAVerifier(((RSAKey) jwk).toRSAPublicKey());
    }

    private JWK firstRsaKey(JWKSet jwkSet) {
        return jwkSet.getKeys().stream()
            .filter(key -> key instanceof RSAKey)
            .findFirst()
            .orElse(null);
    }

    private JWKSet loadJwks(String jwksUri) throws Exception {
        CachedJwks cachedJwks = jwksCache.get(jwksUri);
        long now = System.currentTimeMillis();
        if (Objects.nonNull(cachedJwks) && now - cachedJwks.fetchTime < JWKS_CACHE_MILLIS) {
            return cachedJwks.jwkSet;
        }
        JWKSet jwkSet = JWKSet.load(new URL(jwksUri));
        jwksCache.put(jwksUri, new CachedJwks(jwkSet, now));
        return jwkSet;
    }

    private OidcProviderMetadata discover(String issuerUri) {
        OidcProviderMetadata cachedMetadata = metadataCache.get(issuerUri);
        long now = System.currentTimeMillis();
        if (Objects.nonNull(cachedMetadata) && now - cachedMetadata.getFetchTime() < METADATA_CACHE_MILLIS) {
            return cachedMetadata;
        }
        String discoveryUrl = StringUtils.removeEnd(issuerUri, "/") + "/.well-known/openid-configuration";
        try {
            ResponseEntity<Map> response = restTemplate.getForEntity(discoveryUrl, Map.class);
            Map body = response.getBody();
            if (Objects.isNull(body)) {
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            OidcProviderMetadata metadata = new OidcProviderMetadata();
            metadata.setIssuer(String.valueOf(body.get("issuer")));
            metadata.setAuthorizationEndpoint(String.valueOf(body.get("authorization_endpoint")));
            metadata.setTokenEndpoint(String.valueOf(body.get("token_endpoint")));
            metadata.setJwksUri(String.valueOf(body.get("jwks_uri")));
            metadata.setFetchTime(now);
            metadataCache.put(issuerUri, metadata);
            return metadata;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("load oidc discovery document error, issuer={}", issuerUri, e);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private String resolveUserName(SsoProviderConfig provider, JWTClaimsSet claims)
        throws ParseException {
        String userName = claims.getStringClaim(provider.getUserNameClaim());
        if (StringUtils.isBlank(userName)) {
            userName = claims.getStringClaim(CLAIM_PREFERRED_USERNAME);
        }
        if (StringUtils.isBlank(userName)) {
            userName = claims.getStringClaim(CLAIM_EMAIL);
        }
        if (StringUtils.isBlank(userName)) {
            userName = claims.getStringClaim(CLAIM_SUB);
        }
        return userName;
    }

    private String resolveDisplayName(SsoProviderConfig provider, JWTClaimsSet claims,
        String userName) throws ParseException {
        String displayName = claims.getStringClaim(provider.getDisplayNameClaim());
        if (StringUtils.isBlank(displayName)) {
            displayName = claims.getStringClaim(CLAIM_NAME);
        }
        return StringUtils.isBlank(displayName) ? userName : displayName;
    }

    private String getParam(LoginRequest request, String key) {
        if (Objects.isNull(request.getParams())) {
            return null;
        }
        return request.getParams().get(key);
    }

    private static class CachedJwks {

        private final JWKSet jwkSet;

        private final long fetchTime;

        private CachedJwks(JWKSet jwkSet, long fetchTime) {
            this.jwkSet = jwkSet;
            this.fetchTime = fetchTime;
        }
    }
}
