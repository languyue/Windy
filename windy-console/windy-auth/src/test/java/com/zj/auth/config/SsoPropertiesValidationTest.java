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
    ssoProperties.setProviders(Collections.singletonList(casProvider("cas")));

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
    ssoProperties.setProviders(Arrays.asList(casProvider("cas"), casProvider("cas")));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "重复");
  }

  @Test
  void blankProviderIdShouldFail() {
    ssoProperties.setProviders(Collections.singletonList(casProvider(" ")));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "provider-id");
  }

  @Test
  void blankProviderNameShouldFail() {
    SsoProviderConfig provider = casProvider("cas");
    provider.setProviderName(null);
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "provider-name");
  }

  @Test
  void localOrNullTypeShouldFail() {
    SsoProviderConfig local = casProvider("local");
    local.setType(LoginType.LOCAL);
    ssoProperties.setProviders(Collections.singletonList(local));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "type");

    SsoProviderConfig missing = casProvider("missing");
    missing.setType(null);
    ssoProperties.setProviders(Collections.singletonList(missing));
    assertErrorContains(() -> ssoProperties.validateConfiguration(), "type");
  }

  @Test
  void invalidBindingModeShouldFail() {
    SsoProviderConfig provider = casProvider("cas");
    provider.setBindingMode("UNKNOWN");
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "binding-mode");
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
  void nonPositiveTimeoutShouldFail() {
    SsoProviderConfig provider = casProvider("cas");
    provider.setReadTimeoutMs(0);
    ssoProperties.setProviders(Collections.singletonList(provider));

    assertErrorContains(() -> ssoProperties.validateConfiguration(), "超时");
  }

  private static SsoProviderConfig casProvider(String providerId) {
    SsoProviderConfig provider = new SsoProviderConfig();
    provider.setProviderId(providerId);
    provider.setProviderName("CAS");
    provider.setType(LoginType.CAS);
    provider.setEnabled(true);
    provider.setCasServerUrl("https://cas.example.com");
    provider.setCasServiceUrl("https://windy.example.com/callback");
    return provider;
  }

  private static void assertErrorContains(Runnable action, String keyword) {
    IllegalStateException exception = assertThrows(IllegalStateException.class, action::run);
    assertTrue(exception.getMessage().contains(keyword),
        "异常信息应包含 " + keyword + "，实际: " + exception.getMessage());
  }
}
