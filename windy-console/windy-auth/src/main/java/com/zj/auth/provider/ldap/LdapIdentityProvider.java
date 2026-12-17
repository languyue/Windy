package com.zj.auth.provider.ldap;

import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.util.Hashtable;
import java.util.Objects;
import javax.naming.Context;
import javax.naming.NamingEnumeration;
import javax.naming.directory.Attribute;
import javax.naming.directory.Attributes;
import javax.naming.directory.DirContext;
import javax.naming.directory.InitialDirContext;
import javax.naming.directory.SearchControls;
import javax.naming.directory.SearchResult;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * LDAP 目录认证。
 *
 * <p>支持直接按 DN 模板绑定，也支持先以管理账号搜索用户 DN 再执行绑定。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class LdapIdentityProvider implements IdentityProvider {

    private static final String LDAP_CONTEXT_FACTORY = "com.sun.jndi.ldap.LdapCtxFactory";

    private static final String AUTH_SIMPLE = "simple";

    private final SsoProperties ssoProperties;

    private final UserBindingService userBindingService;

    public LdapIdentityProvider(SsoProperties ssoProperties, UserBindingService userBindingService) {
        this.ssoProperties = ssoProperties;
        this.userBindingService = userBindingService;
    }

    @Override
    public LoginType type() {
        return LoginType.LDAP;
    }

    @Override
    public UserBO authenticate(LoginRequest request) {
        SsoProviderConfig provider = ssoProperties.getProvider(request.getProviderId());
        if (!Objects.equals(LoginType.LDAP, provider.getType())) {
            throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
        }
        String userName = request.getUserName();
        String password = request.getPassword();
        if (StringUtils.isBlank(userName) || StringUtils.isBlank(password)) {
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }

        try {
            String userDn = resolveUserDn(provider, userName);
            if (StringUtils.isBlank(userDn)) {
                throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
            }
            bind(provider, userDn, password);
            String displayName = resolveDisplayName(provider, userName);
            return userBindingService.resolveUser(provider, userName, userName, displayName);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.info("ldap authenticate error, provider={} userName={}", provider.getProviderId(),
                userName, e);
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
    }

    private String resolveUserDn(SsoProviderConfig provider, String userName) throws Exception {
        if (StringUtils.isNotBlank(provider.getBindDnPattern())) {
            return provider.getBindDnPattern().replace("{0}", userName);
        }
        return searchUserDn(provider, userName);
    }

    private String searchUserDn(SsoProviderConfig provider, String userName) throws Exception {
        DirContext context = null;
        try {
            context = createContext(provider, provider.getManagerDn(), provider.getManagerPassword());
            String filter = provider.getUserSearchFilter().replace("{0}", escapeLdap(userName));
            SearchControls searchControls = new SearchControls();
            searchControls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            searchControls.setCountLimit(1);
            NamingEnumeration<SearchResult> results = context.search(provider.getUserSearchBase(),
                filter, searchControls);
            if (!results.hasMore()) {
                return null;
            }
            return results.next().getNameInNamespace();
        } finally {
            closeQuietly(context);
        }
    }

    private void bind(SsoProviderConfig provider, String userDn, String password) throws Exception {
        DirContext context = null;
        try {
            context = createContext(provider, userDn, password);
        } finally {
            closeQuietly(context);
        }
    }

    private String resolveDisplayName(SsoProviderConfig provider, String userName) {
        if (StringUtils.isBlank(provider.getManagerDn())) {
            return userName;
        }
        DirContext context = null;
        try {
            context = createContext(provider, provider.getManagerDn(), provider.getManagerPassword());
            String filter = provider.getUserSearchFilter().replace("{0}", escapeLdap(userName));
            SearchControls searchControls = new SearchControls();
            searchControls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            searchControls.setCountLimit(1);
            NamingEnumeration<SearchResult> results = context.search(provider.getUserSearchBase(),
                filter, searchControls);
            if (!results.hasMore()) {
                return userName;
            }
            Attributes attributes = results.next().getAttributes();
            Attribute displayNameAttribute = attributes.get(provider.getDisplayNameAttribute());
            if (Objects.isNull(displayNameAttribute) || Objects.isNull(displayNameAttribute.get())) {
                return userName;
            }
            return String.valueOf(displayNameAttribute.get());
        } catch (Exception e) {
            log.info("read ldap display name error, userName={}", userName, e);
            return userName;
        } finally {
            closeQuietly(context);
        }
    }

    private DirContext createContext(SsoProviderConfig provider, String principal,
        String credentials) throws Exception {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, LDAP_CONTEXT_FACTORY);
        environment.put(Context.PROVIDER_URL, provider.getLdapUrl());
        environment.put(Context.SECURITY_AUTHENTICATION, AUTH_SIMPLE);
        if (StringUtils.isNotBlank(principal)) {
            environment.put(Context.SECURITY_PRINCIPAL, principal);
        }
        if (StringUtils.isNotBlank(credentials)) {
            environment.put(Context.SECURITY_CREDENTIALS, credentials);
        }
        return new InitialDirContext(environment);
    }

    private void closeQuietly(DirContext context) {
        if (Objects.isNull(context)) {
            return;
        }
        try {
            context.close();
        } catch (Exception e) {
            log.info("close ldap context error", e);
        }
    }

    private String escapeLdap(String value) {
        return value.replace("\\", "\\5c")
            .replace("*", "\\2a")
            .replace("(", "\\28")
            .replace(")", "\\29")
            .replace("\u0000", "\\00");
    }
}
