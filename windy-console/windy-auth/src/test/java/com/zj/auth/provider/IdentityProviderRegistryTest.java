package com.zj.auth.provider;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

/**
 * 认证方式按 LoginType 路由。
 *
 * @author guyuelan
 */
public class IdentityProviderRegistryTest {

  @Test
  void shouldRouteByLoginType() {
    IdentityProvider local = provider(LoginType.LOCAL);
    IdentityProvider oidc = provider(LoginType.OIDC);
    IdentityProviderRegistry registry = new IdentityProviderRegistry(Arrays.asList(local, oidc));

    assertSame(local, registry.getProvider(LoginType.LOCAL));
    assertSame(oidc, registry.getProvider(LoginType.OIDC));
  }

  @Test
  void nullLoginTypeShouldFallbackToLocal() {
    IdentityProvider local = provider(LoginType.LOCAL);
    IdentityProviderRegistry registry = new IdentityProviderRegistry(
        Collections.singletonList(local));

    assertSame(local, registry.getProvider(null), "未指定 loginType 时按本地认证处理");
  }

  @Test
  void unregisteredTypeShouldThrowProviderNotFound() {
    IdentityProviderRegistry registry = new IdentityProviderRegistry(
        Collections.singletonList(provider(LoginType.LOCAL)));

    ApiException exception = assertThrows(ApiException.class,
        () -> registry.getProvider(LoginType.CAS));

    assertEquals(ErrorCode.SSO_PROVIDER_NOT_FIND.getCode(), exception.getCode());
  }

  private static IdentityProvider provider(LoginType loginType) {
    return new IdentityProvider() {
      @Override
      public LoginType type() {
        return loginType;
      }

      @Override
      public UserBO authenticate(LoginRequest request) {
        return new UserBO();
      }
    };
  }
}
