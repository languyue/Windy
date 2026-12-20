package com.zj.auth.provider.ldap;

import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ApiException;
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
 * <p>支持直接按 DN 模板绑定，也支持先以管理账号搜索用户 DN 再执行绑定。
 * 连接与读取均设置超时，DN 与过滤器分别按 RFC 4514 / RFC 4515 转义，
 * 搜索用户时一次性取回 DN 与展示名称，避免重复连接目录服务。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class LdapIdentityProvider implements IdentityProvider {

    private static final String LDAP_CONTEXT_FACTORY = "com.sun.jndi.ldap.LdapCtxFactory";

    private static final String AUTH_SIMPLE = "simple";

    private static final String CONNECT_TIMEOUT_KEY = "com.sun.jndi.ldap.connect.timeout";

    private static final String READ_TIMEOUT_KEY = "com.sun.jndi.ldap.read.timeout";

    private static final String DEFAULT_USER_SEARCH_FILTER = "(uid={0})";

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
            LdapUser ldapUser;
            if (StringUtils.isNotBlank(provider.getBindDnPattern())) {
                String userDn = provider.getBindDnPattern().replace("{0}",
                    escapeDnValue(userName));
                bind(provider, userDn, password);
                ldapUser = new LdapUser(userDn, resolveDisplayName(provider, userName));
            } else {
                ldapUser = searchUser(provider, userName);
                if (Objects.isNull(ldapUser) || StringUtils.isBlank(ldapUser.dn)) {
                    throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
                }
                bind(provider, ldapUser.dn, password);
            }
            String displayName = StringUtils.isBlank(ldapUser.displayName)
                ? userName : ldapUser.displayName;
            return userBindingService.resolveUser(provider, userName, userName, displayName);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.info("ldap authenticate error, provider={} userName={}", provider.getProviderId(),
                userName, e);
            throw new ApiException(ErrorCode.USER_PASSWORD_ERROR);
        }
    }

    /**
     * 单次搜索同时获取用户 DN 与展示名称
     */
    private LdapUser searchUser(SsoProviderConfig provider, String userName) throws Exception {
        DirContext context = null;
        try {
            context = createContext(provider, provider.getManagerDn(), provider.getManagerPassword());
            String filterTemplate = StringUtils.isBlank(provider.getUserSearchFilter())
                ? DEFAULT_USER_SEARCH_FILTER : provider.getUserSearchFilter();
            String filter = filterTemplate.replace("{0}", escapeFilterValue(userName));
            SearchControls searchControls = new SearchControls();
            searchControls.setSearchScope(SearchControls.SUBTREE_SCOPE);
            searchControls.setCountLimit(1);
            if (StringUtils.isNotBlank(provider.getDisplayNameAttribute())) {
                searchControls.setReturningAttributes(
                    new String[]{provider.getDisplayNameAttribute()});
            }
            NamingEnumeration<SearchResult> results = context.search(provider.getUserSearchBase(),
                filter, searchControls);
            try {
                if (!results.hasMore()) {
                    return null;
                }
                SearchResult result = results.next();
                String userDn = result.getNameInNamespace();
                String displayName = readAttribute(result.getAttributes(),
                    provider.getDisplayNameAttribute());
                return new LdapUser(userDn, displayName);
            } finally {
                closeEnumerationQuietly(results);
            }
        } finally {
            closeQuietly(context);
        }
    }

    private String readAttribute(Attributes attributes, String attributeName) {
        if (Objects.isNull(attributes) || StringUtils.isBlank(attributeName)) {
            return null;
        }
        try {
            Attribute attribute = attributes.get(attributeName);
            if (Objects.isNull(attribute) || Objects.isNull(attribute.get())) {
                return null;
            }
            return String.valueOf(attribute.get());
        } catch (Exception e) {
            log.debug("read ldap attribute error, attribute={}", attributeName);
            return null;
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
        try {
            LdapUser ldapUser = searchUser(provider, userName);
            if (Objects.nonNull(ldapUser) && StringUtils.isNotBlank(ldapUser.displayName)) {
                return ldapUser.displayName;
            }
        } catch (Exception e) {
            log.info("read ldap display name error, userName={}", userName, e);
        }
        return userName;
    }

    private DirContext createContext(SsoProviderConfig provider, String principal,
        String credentials) throws Exception {
        Hashtable<String, String> environment = new Hashtable<>();
        environment.put(Context.INITIAL_CONTEXT_FACTORY, LDAP_CONTEXT_FACTORY);
        environment.put(Context.PROVIDER_URL, provider.getLdapUrl());
        environment.put(Context.SECURITY_AUTHENTICATION, AUTH_SIMPLE);
        environment.put(CONNECT_TIMEOUT_KEY,
            String.valueOf(Math.max(provider.getConnectTimeoutMs(), 100)));
        environment.put(READ_TIMEOUT_KEY,
            String.valueOf(Math.max(provider.getReadTimeoutMs(), 100)));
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

    private void closeEnumerationQuietly(NamingEnumeration<?> enumeration) {
        if (Objects.isNull(enumeration)) {
            return;
        }
        try {
            enumeration.close();
        } catch (Exception e) {
            log.debug("close ldap search result error");
        }
    }

    /**
     * RFC 4514 DN 属性值转义，防止用户名注入额外的 RDN
     */
    private String escapeDnValue(String value) {
        if (Objects.isNull(value)) {
            return value;
        }
        int length = value.length();
        StringBuilder escaped = new StringBuilder(length + 8);
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\':
                case ',':
                case '+':
                case '"':
                case '<':
                case '>':
                case ';':
                    escaped.append('\\').append(c);
                    break;
                case '\u0000':
                    escaped.append("\\00");
                    break;
                case ' ':
                    if (i == 0 || i == length - 1) {
                        escaped.append('\\');
                    }
                    escaped.append(c);
                    break;
                case '#':
                    if (i == 0) {
                        escaped.append('\\');
                    }
                    escaped.append(c);
                    break;
                default:
                    escaped.append(c);
            }
        }
        return escaped.toString();
    }

    /**
     * RFC 4515 LDAP 过滤器值转义
     */
    private String escapeFilterValue(String value) {
        return value.replace("\\", "\\5c")
            .replace("*", "\\2a")
            .replace("(", "\\28")
            .replace(")", "\\29")
            .replace("\u0000", "\\00");
    }

    private static class LdapUser {

        private final String dn;

        private final String displayName;

        private LdapUser(String dn, String displayName) {
            this.dn = dn;
            this.displayName = displayName;
        }
    }
}
