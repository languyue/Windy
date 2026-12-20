package com.zj.auth.provider.oidc;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSVerifier;
import com.nimbusds.jose.crypto.ECDSAVerifier;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jose.crypto.RSASSAVerifier;
import com.nimbusds.jose.jwk.ECKey;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Arrays;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * OIDC 授权码登录。
 *
 * <p>自行实现授权码流程而不启用 oauth2Login 过滤器，避免与无状态 JWT 过滤链冲突。
 * 发现文档与 JWKS 按 issuer 缓存，减少认证中心压力；同时对发现文档的 issuer 与端点、
 * id_token 的算法白名单、audience/azp/nonce 做严格校验。</p>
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

    private static final String CLAIM_AZP = "azp";

    private static final String CLAIM_EMAIL = "email";

    private static final String CLAIM_PREFERRED_USERNAME = "preferred_username";

    private static final String CLAIM_NAME = "name";

    private static final Set<JWSAlgorithm> RSA_ALGORITHMS = new HashSet<>(Arrays.asList(
        JWSAlgorithm.RS256, JWSAlgorithm.RS384, JWSAlgorithm.RS512,
        JWSAlgorithm.PS256, JWSAlgorithm.PS384, JWSAlgorithm.PS512));

    private static final Set<JWSAlgorithm> EC_ALGORITHMS = new HashSet<>(Arrays.asList(
        JWSAlgorithm.ES256, JWSAlgorithm.ES384, JWSAlgorithm.ES512));

    private final SsoProperties ssoProperties;

    private final UserBindingService userBindingService;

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
        OidcProviderMetadata metadata = discover(provider);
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
            OidcProviderMetadata metadata = discover(provider);
            String idToken = exchangeIdToken(provider, metadata, code);
            JWTClaimsSet claims = verifyIdToken(provider, metadata, idToken, nonce);
            String externalId = claims.getStringClaim(CLAIM_SUB);
            if (StringUtils.isBlank(externalId)) {
                log.info("oidc id_token subject is empty, provider={}", provider.getProviderId());
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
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
        ResponseEntity<Map> response = createRestTemplate(provider).postForEntity(
            metadata.getTokenEndpoint(), requestEntity, Map.class);
        Map body = response.getBody();
        Object idToken = Objects.isNull(body) ? null : body.get("id_token");
        if (!(idToken instanceof String) || StringUtils.isBlank((String) idToken)) {
            log.info("oidc token response does not contain id_token, provider={}",
                provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        return ((String) idToken).trim();
    }

    private JWTClaimsSet verifyIdToken(SsoProviderConfig provider, OidcProviderMetadata metadata,
        String idToken, String nonce) throws Exception {
        SignedJWT signedJWT = SignedJWT.parse(idToken);
        if (!verifySignature(provider, metadata, signedJWT)) {
            log.info("oidc id_token signature verify failed, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }

        JWTClaimsSet claims = signedJWT.getJWTClaimsSet();
        String expectedIssuer = normalizeIssuer(metadata.getIssuer());
        if (StringUtils.isBlank(expectedIssuer)
            || !Objects.equals(expectedIssuer, normalizeIssuer(claims.getIssuer()))) {
            log.info("oidc id_token issuer mismatch, expect={} actual={}", expectedIssuer,
                claims.getIssuer());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (StringUtils.isBlank(provider.getClientId())) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        List<String> audience = claims.getAudience();
        if (Objects.isNull(audience) || !audience.contains(provider.getClientId())) {
            log.info("oidc id_token audience mismatch, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String azp = claims.getStringClaim(CLAIM_AZP);
        if (Objects.nonNull(azp) && !Objects.equals(azp, provider.getClientId())) {
            log.info("oidc id_token azp mismatch, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (audience.size() > 1 && !Objects.equals(azp, provider.getClientId())) {
            log.info("oidc id_token has multiple audiences without matching azp, provider={}",
                provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        Date expirationTime = claims.getExpirationTime();
        if (Objects.isNull(expirationTime) || expirationTime.before(new Date())) {
            log.info("oidc id_token is expired, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        Date notBeforeTime = claims.getNotBeforeTime();
        if (Objects.nonNull(notBeforeTime) && notBeforeTime.after(new Date())) {
            log.info("oidc id_token is not yet valid, provider={}", provider.getProviderId());
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (StringUtils.isBlank(nonce)
            || !Objects.equals(nonce, claims.getStringClaim(CLAIM_NONCE))) {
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
        JWSAlgorithm algorithm = signedJWT.getHeader().getAlgorithm();
        if (Objects.isNull(algorithm)) {
            return null;
        }
        if (JWSAlgorithm.HS256.equals(algorithm)) {
            if (StringUtils.isBlank(provider.getClientSecret())) {
                return null;
            }
            return new MACVerifier(provider.getClientSecret().getBytes(StandardCharsets.UTF_8));
        }
        boolean rsaAlgorithm = RSA_ALGORITHMS.contains(algorithm);
        boolean ecAlgorithm = EC_ALGORITHMS.contains(algorithm);
        if (!rsaAlgorithm && !ecAlgorithm) {
            log.info("oidc id_token algorithm is not allowed, provider={} algorithm={}",
                provider.getProviderId(), algorithm.getName());
            return null;
        }

        JWKSet jwkSet = loadJwks(provider, metadata.getJwksUri());
        String keyId = signedJWT.getHeader().getKeyID();
        JWK jwk = selectJwk(jwkSet, keyId, rsaAlgorithm);
        if (Objects.isNull(jwk)) {
            return null;
        }
        if (Objects.nonNull(jwk.getAlgorithm()) && !jwk.getAlgorithm().equals(algorithm)) {
            log.info("oidc jwk algorithm mismatch, provider={} jwk={} token={}",
                provider.getProviderId(), jwk.getAlgorithm(), algorithm);
            return null;
        }
        if (rsaAlgorithm && jwk instanceof RSAKey) {
            return new RSASSAVerifier(((RSAKey) jwk).toRSAPublicKey());
        }
        if (ecAlgorithm && jwk instanceof ECKey) {
            return new ECDSAVerifier((ECKey) jwk);
        }
        return null;
    }

    private JWK selectJwk(JWKSet jwkSet, String keyId, boolean rsaAlgorithm) {
        if (jwkSet.getKeys() == null) {
            return null;
        }
        if (StringUtils.isNotBlank(keyId)) {
            JWK jwk = jwkSet.getKeyByKeyId(keyId);
            return isUsableKey(jwk, rsaAlgorithm) ? jwk : null;
        }
        return jwkSet.getKeys().stream()
            .filter(key -> isUsableKey(key, rsaAlgorithm))
            .findFirst()
            .orElse(null);
    }

    private boolean isUsableKey(JWK jwk, boolean rsaAlgorithm) {
        if (Objects.isNull(jwk)) {
            return false;
        }
        KeyUse keyUse = jwk.getKeyUse();
        if (Objects.nonNull(keyUse) && !KeyUse.SIGNATURE.equals(keyUse)) {
            return false;
        }
        return rsaAlgorithm ? jwk instanceof RSAKey : jwk instanceof ECKey;
    }

    private JWKSet loadJwks(SsoProviderConfig provider, String jwksUri) throws Exception {
        CachedJwks cachedJwks = jwksCache.get(jwksUri);
        long now = System.currentTimeMillis();
        if (Objects.nonNull(cachedJwks) && now - cachedJwks.fetchTime < JWKS_CACHE_MILLIS) {
            return cachedJwks.jwkSet;
        }
        String body = createRestTemplate(provider).getForObject(jwksUri, String.class);
        if (StringUtils.isBlank(body)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        JWKSet jwkSet = JWKSet.parse(body);
        jwksCache.put(jwksUri, new CachedJwks(jwkSet, now));
        return jwkSet;
    }

    private OidcProviderMetadata discover(SsoProviderConfig provider) {
        String issuerUri = provider.getIssuerUri();
        validateEndpoint(issuerUri, "issuer", false);
        String cacheKey = normalizeIssuer(issuerUri);
        OidcProviderMetadata cachedMetadata = metadataCache.get(cacheKey);
        long now = System.currentTimeMillis();
        if (Objects.nonNull(cachedMetadata)
            && now - cachedMetadata.getFetchTime() < METADATA_CACHE_MILLIS) {
            return cachedMetadata;
        }
        boolean httpsRequired = issuerUri.trim().toLowerCase(Locale.ROOT).startsWith("https://");
        String discoveryUrl = StringUtils.removeEnd(issuerUri.trim(), "/")
            + "/.well-known/openid-configuration";
        try {
            ResponseEntity<Map> response = createRestTemplate(provider).getForEntity(discoveryUrl,
                Map.class);
            Map body = response.getBody();
            if (Objects.isNull(body)) {
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            String discoveredIssuer = readRequiredString(body, "issuer");
            if (!Objects.equals(cacheKey, normalizeIssuer(discoveredIssuer))) {
                log.info("oidc discovery issuer mismatch, expect={} actual={}", cacheKey,
                    discoveredIssuer);
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            OidcProviderMetadata metadata = new OidcProviderMetadata();
            metadata.setIssuer(discoveredIssuer);
            metadata.setAuthorizationEndpoint(validateEndpoint(
                readRequiredString(body, "authorization_endpoint"), "authorization_endpoint",
                httpsRequired));
            metadata.setTokenEndpoint(validateEndpoint(readRequiredString(body, "token_endpoint"),
                "token_endpoint", httpsRequired));
            metadata.setJwksUri(validateEndpoint(readRequiredString(body, "jwks_uri"), "jwks_uri",
                httpsRequired));
            metadata.setFetchTime(now);
            metadataCache.put(cacheKey, metadata);
            return metadata;
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("load oidc discovery document error, issuer={}", issuerUri, e);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private String readRequiredString(Map body, String key) {
        Object value = body.get(key);
        if (!(value instanceof String) || StringUtils.isBlank((String) value)) {
            log.info("oidc discovery document missing required field: {}", key);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        return ((String) value).trim();
    }

    private String validateEndpoint(String endpoint, String field, boolean httpsRequired) {
        if (StringUtils.isBlank(endpoint)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String trimmed = endpoint.trim();
        try {
            URI uri = new URI(trimmed);
            String scheme = uri.getScheme();
            if (Objects.isNull(scheme)
                || !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                || StringUtils.isBlank(uri.getHost())) {
                log.info("oidc endpoint is not a valid absolute http(s) url, field={}", field);
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            if (httpsRequired && !"https".equalsIgnoreCase(scheme)) {
                log.info("oidc endpoint must use https, field={}", field);
                throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
            }
            return trimmed;
        } catch (URISyntaxException e) {
            log.info("oidc endpoint syntax error, field={}", field);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private RestTemplate createRestTemplate(SsoProviderConfig provider) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(provider.getConnectTimeoutMs(), 100));
        factory.setReadTimeout(Math.max(provider.getReadTimeoutMs(), 100));
        return new RestTemplate(factory);
    }

    private String normalizeIssuer(String issuer) {
        if (Objects.isNull(issuer)) {
            return null;
        }
        return StringUtils.removeEnd(issuer.trim(), "/");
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
