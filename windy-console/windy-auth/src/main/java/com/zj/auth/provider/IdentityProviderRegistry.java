package com.zj.auth.provider;

import com.zj.common.exception.ApiException;
import com.zj.contract.auth.LoginType;
import com.zj.contract.exception.ErrorCode;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * 认证方式路由。
 *
 * @author guyuelan
 */
@Component
public class IdentityProviderRegistry {

    private final Map<LoginType, IdentityProvider> providers = new EnumMap<>(LoginType.class);

    public IdentityProviderRegistry(List<IdentityProvider> identityProviders) {
        identityProviders.forEach(provider -> providers.put(provider.type(), provider));
    }

    public IdentityProvider getProvider(LoginType loginType) {
        LoginType targetType = Objects.isNull(loginType) ? LoginType.LOCAL : loginType;
        IdentityProvider identityProvider = providers.get(targetType);
        if (Objects.isNull(identityProvider)) {
            throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
        }
        return identityProvider;
    }
}
