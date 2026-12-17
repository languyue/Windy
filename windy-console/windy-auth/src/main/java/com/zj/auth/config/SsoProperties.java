package com.zj.auth.config;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Data;
import org.apache.commons.lang.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SSO 全局配置。
 *
 * @author guyuelan
 */
@Data
@ConfigurationProperties(prefix = "windy.sso")
public class SsoProperties {

    /**
     * 前端回调页地址，SSO 回调后携带一次性 code 跳转到该页面
     */
    private String frontendCallbackUrl = "/#/sso-callback";

    /**
     * 提供商列表
     */
    private List<SsoProviderConfig> providers = new ArrayList<>();

    public SsoProviderConfig getProvider(String providerId) {
        if (StringUtils.isBlank(providerId) || Objects.isNull(providers)) {
            throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
        }
        return providers.stream()
            .filter(provider -> provider.isEnabled()
                && Objects.equals(providerId, provider.getProviderId()))
            .findFirst()
            .orElseThrow(() -> new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND));
    }

    public List<SsoProviderConfig> getEnabledProviders() {
        List<SsoProviderConfig> enabledProviders = new ArrayList<>();
        if (Objects.isNull(providers)) {
            return enabledProviders;
        }
        providers.stream().filter(SsoProviderConfig::isEnabled).forEach(enabledProviders::add);
        return enabledProviders;
    }
}
