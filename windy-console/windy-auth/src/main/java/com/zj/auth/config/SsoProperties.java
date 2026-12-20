package com.zj.auth.config;

import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import javax.annotation.PostConstruct;
import lombok.Data;
import org.apache.commons.lang.StringUtils;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * SSO 全局配置。
 *
 * <p>启动时校验必填字段、providerId 唯一性与各认证方式的必需参数，
 * 配置错误直接阻止启动，避免带病运行到登录时才暴露问题。</p>
 *
 * @author guyuelan
 */
@Data
@ConfigurationProperties(prefix = "windy.sso")
public class SsoProperties {

    private static final String BINDING_MODE_AUTO = "AUTO_BY_USERNAME";

    private static final String BINDING_MODE_MANUAL = "MANUAL";

    /**
     * 前端回调页地址，SSO 回调后携带一次性 code 跳转到该页面
     */
    private String frontendCallbackUrl = "/#/sso-callback";

    /**
     * 提供商列表
     */
    private List<SsoProviderConfig> providers = new ArrayList<>();

    @PostConstruct
    public void validate() {
        validateConfiguration();
    }

    /**
     * 校验 SSO 配置合法性，违规时抛出 IllegalStateException 终止启动
     */
    public void validateConfiguration() {
        if (StringUtils.isBlank(frontendCallbackUrl)) {
            throw new IllegalStateException("SSO 配置错误: frontend-callback-url 不能为空");
        }
        if (Objects.isNull(providers)) {
            return;
        }
        Set<String> seenProviderIds = new HashSet<>();
        for (SsoProviderConfig provider : providers) {
            if (Objects.isNull(provider)) {
                throw new IllegalStateException("SSO 配置错误: 存在空的 provider 配置");
            }
            String providerId = StringUtils.trimToEmpty(provider.getProviderId());
            if (StringUtils.isBlank(providerId)) {
                throw new IllegalStateException("SSO 配置错误: provider-id 不能为空");
            }
            if (!seenProviderIds.add(providerId)) {
                throw new IllegalStateException("SSO 配置错误: provider-id 重复: " + providerId);
            }
            if (StringUtils.isBlank(provider.getProviderName())) {
                throw new IllegalStateException(
                    "SSO 配置错误: providerId=" + providerId + " 缺少 provider-name");
            }
            LoginType type = provider.getType();
            if (Objects.isNull(type) || Objects.equals(LoginType.LOCAL, type)) {
                throw new IllegalStateException("SSO 配置错误: providerId=" + providerId
                    + " type 仅支持 OIDC/CAS/LDAP");
            }
            String bindingMode = provider.getBindingMode();
            if (StringUtils.isNotBlank(bindingMode)
                && !Objects.equals(BINDING_MODE_AUTO, bindingMode.trim())
                && !Objects.equals(BINDING_MODE_MANUAL, bindingMode.trim())) {
                throw new IllegalStateException("SSO 配置错误: providerId=" + providerId
                    + " binding-mode 仅支持 AUTO_BY_USERNAME/MANUAL");
            }
            if (provider.getConnectTimeoutMs() <= 0 || provider.getReadTimeoutMs() <= 0) {
                throw new IllegalStateException(
                    "SSO 配置错误: providerId=" + providerId + " 超时时间必须大于 0");
            }
            validateProviderFields(providerId, type, provider);
        }
    }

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

    private void validateProviderFields(String providerId, LoginType type,
        SsoProviderConfig provider) {
        if (Objects.equals(LoginType.OIDC, type)) {
            requireNotBlank(providerId, "issuer-uri", provider.getIssuerUri());
            requireNotBlank(providerId, "client-id", provider.getClientId());
            requireNotBlank(providerId, "redirect-uri", provider.getRedirectUri());
            return;
        }
        if (Objects.equals(LoginType.CAS, type)) {
            requireNotBlank(providerId, "cas-server-url", provider.getCasServerUrl());
            requireNotBlank(providerId, "cas-service-url", provider.getCasServiceUrl());
            return;
        }
        if (Objects.equals(LoginType.LDAP, type)) {
            requireNotBlank(providerId, "ldap-url", provider.getLdapUrl());
            if (StringUtils.isBlank(provider.getUserSearchBase())
                && StringUtils.isBlank(provider.getBindDnPattern())) {
                throw new IllegalStateException("SSO 配置错误: providerId=" + providerId
                    + " 需要配置 user-search-base 或 bind-dn-pattern");
            }
        }
    }

    private void requireNotBlank(String providerId, String field, String value) {
        if (StringUtils.isBlank(value)) {
            throw new IllegalStateException(
                "SSO 配置错误: providerId=" + providerId + " 缺少 " + field);
        }
    }
}
