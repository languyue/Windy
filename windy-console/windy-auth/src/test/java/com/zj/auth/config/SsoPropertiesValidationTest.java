package com.zj.auth.config;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.interaction.auth.LoginType;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * SSO 配置启动校验：providerId 唯一性与必填字段。
 *
 * @author guyuelan
 */
public class SsoPropertiesValidationTest {

  private SsoProperties ssoProperties;

  @BeforeEach
  void setUp() {
    ssoProperties = new SsoProperties();
    ssoProperties.setFrontendCallbackUrl("/#/sso-callback");
  }

  @Test
  void validConfigurationShouldPass() {
    SsoProviderConfig oidc = oidcProvider("oidc");
    SsoProviderConfig cas = new SsoProviderConfig();
    cas.setProviderId("cas");
    cas.setProviderName("CAS");
    cas.setType(LoginType.CAS);
    cas.setCasServerUrl("https://cas.example.com");
    cas.setCasServiceUrl("https://windy.example.com/callback");
    SsoProviderConfig ldap = new SsoProviderConfig();
    ldap.setProviderId("ldap");
    ldap.setProviderName("LDAP");
    ldap.setType(LoginType.LDAP);
    ldap.setLdapUrl("ldap://ldap.example.com:389");
    ldap.setUserSearchBase("ou=users,dc=example,dc=com");
    ssoProperties.setProviders(Arrays.asList(oidc, cas, ldap));

    assertDoesNotThrow(() -> ssoProperties.validateConfiguration());
  }

  @Test
  void emptyProvidersShouldPass() {
    ssoProperties.setProviders(Collections.emptyList());

    assertDoesNotThrow(() -> ssoProperties.validateConfiguration());
  }

  @Test
  void blankFrontendCallbackUrlShouldFail() {
    ssoProperties.setFrontendCallbackUrl(" ");

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "frontend-callback-url");
  }

  @Test
  void duplicateProviderIdShouldFail() {
    ssoProperties.setProviders(Arrays.asList(oidcProvider("oidc"), oidcProvider("oidc")));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "重复");
  }

  @Test
  void blankProviderIdShouldFail() {
    ssoProperties.setProviders(Collections.singletonList(oidcProvider(" ")));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "provider-id");
  }

  @Test
  void blankProviderNameShouldFail() {
    SsoProviderConfig provider = oidcProvider("oidc");
    provider.setProviderName(null);
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "provider-name");
  }

  @Test
  void localOrNullTypeShouldFail() {
    SsoProviderConfig local = oidcProvider("local");
    local.setType(LoginType.LOCAL);
    ssoProperties.setProviders(Collections.singletonList(local));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "type");

    SsoProviderConfig missing = oidcProvider("missing");
    missing.setType(null);
    ssoProperties.setProviders(Collections.singletonList(missing));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "type");
  }

  @Test
  void invalidBindingModeShouldFail() {
    SsoProviderConfig provider = oidcProvider("oidc");
    provider.setBindingMode("UNKNOWN");
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "binding-mode");
  }

  @Test
  void oidcMissingRequiredFieldsShouldFail() {
    SsoProviderConfig provider = oidcProvider("oidc");
    provider.setIssuerUri(null);
    ssoProperties.setProviders(Collections.singletonList(provider));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "issuer-uri");

    provider = oidcProvider("oidc");
    provider.setClientId(" ");
    ssoProperties.setProviders(Collections.singletonList(provider));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "client-id");

    provider = oidcProvider("oidc");
    provider.setRedirectUri(null);
    ssoProperties.setProviders(Collections.singletonList(provider));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "redirect-uri");
  }

  @Test
  void casMissingRequiredFieldsShouldFail() {
    SsoProviderConfig provider = new SsoProviderConfig();
    provider.setProviderId("cas");
    provider.setProviderName("CAS");
    provider.setType(LoginType.CAS);
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "cas-server-url");
  }

  @Test
  void ldapMissingSearchConfigShouldFail() {
    SsoProviderConfig provider = new SsoProviderConfig();
    provider.setProviderId("ldap");
    provider.setProviderName("LDAP");
    provider.setType(LoginType.LDAP);
    provider.setLdapUrl("ldap://ldap.example.com:389");
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "user-search-base");
  }

  @Test
  void nonPositiveTimeoutShouldFail() {
    SsoProviderConfig provider = oidcProvider("oidc");
    provider.setReadTimeoutMs(0);
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "超时");
  }

  private static SsoProviderConfig oidcProvider(String providerId) {
    SsoProviderConfig provider = new SsoProviderConfig();
    provider.setProviderId(providerId);
    provider.setProviderName("OIDC");
    provider.setType(LoginType.OIDC);
    provider.setEnabled(true);
    provider.setIssuerUri("https://idp.example.com");
    provider.setClientId("windy");
    provider.setRedirectUri("https://windy.example.com/callback");
    return provider;
  }

  private static void assertErrorContains(Runnable action, String keyword) {
    IllegalStateException exception = assertThrows(IllegalStateException.class, action::run);
    assertTrue(exception.getMessage().contains(keyword),
        "异常信息应包含 " + keyword + "，实际: " + exception.getMessage());
  }
}
