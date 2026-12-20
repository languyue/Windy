package com.zj.auth.provider.oidc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * OIDC id_token 的签名与声明校验。
 *
 * <p>用本地 HTTP 服务模拟认证中心的 discovery、JWKS 与 token 端点。</p>
 *
 * @author guyuelan
 */
public class OidcIdentityProviderTest {

  private static final String CLIENT_SECRET = "0123456789abcdef0123456789abcdef0123456789abcdef";

  private HttpServer server;

  private String issuer;

  private RSAKey rsaKey;

  private SsoProviderConfig provider;

  private SsoProperties ssoProperties;

  private UserBindingService userBindingService;

  private OidcIdentityProvider oidcProvider;

  private UserBO user;

  private volatile String idTokenToReturn;

  @BeforeEach
  void setUp() throws Exception {
    KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
    generator.initialize(2048);
    KeyPair keyPair = generator.generateKeyPair();
    rsaKey = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
        .privateKey((RSAPrivateKey) keyPair.getPrivate())
        .keyID("kid-1")
        .keyUse(KeyUse.SIGNATURE)
        .algorithm(JWSAlgorithm.RS256)
        .build();

    server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    issuer = "http://127.0.0.1:" + server.getAddress().getPort();
    server.createContext("/.well-known/openid-configuration",
        exchange -> respond(exchange, discoveryDocument(issuer)));
    server.createContext("/jwks",
        exchange -> respond(exchange, new JWKSet(rsaKey.toPublicJWK()).toString()));
    server.createContext("/token", exchange -> respond(exchange,
        "{\"id_token\":\"" + idTokenToReturn + "\"}"));
    server.start();

    provider = new SsoProviderConfig();
    provider.setProviderId("mock-oidc");
    provider.setProviderName("Mock OIDC");
    provider.setType(LoginType.OIDC);
    provider.setEnabled(true);
    provider.setIssuerUri(issuer);
    provider.setClientId("windy-client");
    provider.setClientSecret(CLIENT_SECRET);
    provider.setRedirectUri("http://localhost/v1/devops/sso/oauth2/callback");
    ssoProperties = new SsoProperties();
    ssoProperties.setProviders(Collections.singletonList(provider));

    userBindingService = mock(UserBindingService.class);
    oidcProvider = new OidcIdentityProvider(ssoProperties, userBindingService);
    user = new UserBO();
    user.setUserId("u1");
    user.setUserName("windy");
    user.setStatus(1);
    when(userBindingService.resolveUser(eq(provider), eq("sub-1"), eq("windy"), anyString()))
        .thenReturn(user);
  }

  @AfterEach
  void tearDown() {
    if (server != null) {
      server.stop(0);
    }
  }

  @Test
  void validIdTokenShouldResolveUser() throws Exception {
    idTokenToReturn = rsaToken(validClaims());

    UserBO result = oidcProvider.authenticate(loginRequest());

    assertSame(user, result);
    verify(userBindingService).resolveUser(eq(provider), eq("sub-1"), eq("windy"),
        eq("Windy User"));
  }

  @Test
  void nonceMismatchShouldBeRejected() throws Exception {
    idTokenToReturn = rsaToken(validClaims().claim("nonce", "other-nonce"));

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void expiredIdTokenShouldBeRejected() throws Exception {
    idTokenToReturn = rsaToken(validClaims()
        .expirationTime(new Date(System.currentTimeMillis() - 60_000L)));

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void audienceMismatchShouldBeRejected() throws Exception {
    idTokenToReturn = rsaToken(validClaims().audience("other-client"));

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void multipleAudiencesWithoutMatchingAzpShouldBeRejected() throws Exception {
    idTokenToReturn = rsaToken(validClaims()
        .audience(Arrays.asList("windy-client", "other-client")));

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void azpMismatchShouldBeRejected() throws Exception {
    idTokenToReturn = rsaToken(validClaims().claim("azp", "other-client"));

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void multipleAudiencesWithMatchingAzpShouldPass() throws Exception {
    idTokenToReturn = rsaToken(validClaims()
        .audience(Arrays.asList("windy-client", "other-client"))
        .claim("azp", "windy-client"));

    assertSame(user, oidcProvider.authenticate(loginRequest()));
  }

  @Test
  void hs256IdTokenShouldOnlyBeAllowedWhenClientSecretConfigured() throws Exception {
    idTokenToReturn = hmacToken(JWSAlgorithm.HS256, validClaims());

    provider.setClientSecret(" ");
    assertAuthenticateFailed();
    assertUserNeverResolved();

    provider.setClientSecret(CLIENT_SECRET);
    assertSame(user, oidcProvider.authenticate(loginRequest()));
  }

  @Test
  void unsupportedAlgorithmShouldBeRejected() throws Exception {
    idTokenToReturn = hmacToken(JWSAlgorithm.HS384, validClaims());

    assertAuthenticateFailed();
    assertUserNeverResolved();
  }

  @Test
  void discoveryIssuerMismatchShouldBeRejected() throws Exception {
    HttpServer evilServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    String evilIssuer = "http://127.0.0.1:" + evilServer.getAddress().getPort();
    try {
      String document = "{"
          + "\"issuer\":\"http://evil.example.com\","
          + "\"authorization_endpoint\":\"" + evilIssuer + "/authorize\","
          + "\"token_endpoint\":\"" + evilIssuer + "/token\","
          + "\"jwks_uri\":\"" + evilIssuer + "/jwks\"}";
      evilServer.createContext("/.well-known/openid-configuration",
          exchange -> respond(exchange, document));
      evilServer.start();

      SsoProviderConfig evilProvider = new SsoProviderConfig();
      evilProvider.setProviderId("evil-oidc");
      evilProvider.setType(LoginType.OIDC);
      evilProvider.setEnabled(true);
      evilProvider.setIssuerUri(evilIssuer);
      evilProvider.setClientId("windy-client");
      evilProvider.setClientSecret(CLIENT_SECRET);
      evilProvider.setRedirectUri("http://localhost/callback");
      ssoProperties.setProviders(Arrays.asList(provider, evilProvider));

      LoginRequest request = loginRequest();
      request.setProviderId("evil-oidc");
      ApiException exception = assertThrows(ApiException.class,
          () -> oidcProvider.authenticate(request));
      assertEquals(ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(), exception.getCode());
      assertUserNeverResolved();
    } finally {
      evilServer.stop(0);
    }
  }

  private void assertAuthenticateFailed() {
    ApiException exception = assertThrows(ApiException.class,
        () -> oidcProvider.authenticate(loginRequest()));
    assertEquals(ErrorCode.SSO_AUTHENTICATE_ERROR.getCode(), exception.getCode());
  }

  private void assertUserNeverResolved() {
    verify(userBindingService, never()).resolveUser(any(), any(), any(), any());
  }

  private LoginRequest loginRequest() {
    LoginRequest loginRequest = new LoginRequest();
    loginRequest.setLoginType(LoginType.OIDC);
    loginRequest.setProviderId("mock-oidc");
    Map<String, String> params = new HashMap<>();
    params.put("code", "auth-code");
    params.put("nonce", "nonce-1");
    loginRequest.setParams(params);
    return loginRequest;
  }

  private JWTClaimsSet.Builder validClaims() {
    return new JWTClaimsSet.Builder()
        .issuer(issuer)
        .subject("sub-1")
        .audience("windy-client")
        .claim("preferred_username", "windy")
        .claim("name", "Windy User")
        .claim("nonce", "nonce-1")
        .expirationTime(new Date(System.currentTimeMillis() + 300_000L));
  }

  private String rsaToken(JWTClaimsSet.Builder claimsBuilder) throws Exception {
    SignedJWT jwt = new SignedJWT(
        new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("kid-1").build(),
        claimsBuilder.build());
    jwt.sign(new RSASSASigner(rsaKey));
    return jwt.serialize();
  }

  private String hmacToken(JWSAlgorithm algorithm, JWTClaimsSet.Builder claimsBuilder)
      throws Exception {
    SignedJWT jwt = new SignedJWT(
        new JWSHeader.Builder(algorithm).keyID("kid-1").build(),
        claimsBuilder.build());
    jwt.sign(new MACSigner(CLIENT_SECRET.getBytes(StandardCharsets.UTF_8)));
    return jwt.serialize();
  }

  private static String discoveryDocument(String issuer) {
    return "{"
        + "\"issuer\":\"" + issuer + "\","
        + "\"authorization_endpoint\":\"" + issuer + "/authorize\","
        + "\"token_endpoint\":\"" + issuer + "/token\","
        + "\"jwks_uri\":\"" + issuer + "/jwks\""
        + "}";
  }

  private static void respond(HttpExchange exchange, String body) throws IOException {
    try (InputStream in = exchange.getRequestBody()) {
      while (in.read() != -1) {
        // drain request body before writing response
      }
    }
    byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
    exchange.getResponseHeaders().add("Content-Type", "application/json; charset=UTF-8");
    exchange.sendResponseHeaders(200, bytes.length);
    try (OutputStream out = exchange.getResponseBody()) {
      out.write(bytes);
    }
  }
}
