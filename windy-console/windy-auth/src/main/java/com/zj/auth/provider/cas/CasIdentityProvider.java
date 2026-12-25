package com.zj.auth.provider.cas;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.zj.auth.config.SsoProperties;
import com.zj.auth.config.SsoProviderConfig;
import com.zj.auth.provider.IdentityProvider;
import com.zj.auth.service.UserBindingService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.LoginRequest;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * CAS 2.0 票据认证。
 *
 * <p>优先使用 serviceValidate 的 JSON 响应，认证中心不支持 JSON 时回退解析 XML。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class CasIdentityProvider implements IdentityProvider {

    private static final Pattern USER_PATTERN = Pattern.compile("<cas:user>(.*?)</cas:user>");

    private final SsoProperties ssoProperties;

    private final UserBindingService userBindingService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    public CasIdentityProvider(SsoProperties ssoProperties, UserBindingService userBindingService) {
        this.ssoProperties = ssoProperties;
        this.userBindingService = userBindingService;
    }

    @Override
    public LoginType type() {
        return LoginType.CAS;
    }

    /**
     * 生成 CAS 登录页跳转地址。
     */
    public String buildLoginUrl(SsoProviderConfig provider) {
        return UriComponentsBuilder.fromHttpUrl(StringUtils.removeEnd(provider.getCasServerUrl(), "/")
                + "/login")
            .queryParam("service", provider.getCasServiceUrl())
            .build()
            .toUriString();
    }

    @Override
    public UserBO authenticate(LoginRequest request) {
        SsoProviderConfig provider = ssoProperties.getProvider(request.getProviderId());
        if (!Objects.equals(LoginType.CAS, provider.getType())) {
            throw new ApiException(ErrorCode.SSO_PROVIDER_NOT_FIND);
        }
        String ticket = getParam(request, "ticket");
        if (StringUtils.isBlank(ticket)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }

        try {
            CasUser casUser = validateTicket(provider, ticket);
            return userBindingService.resolveUser(provider, casUser.userName, casUser.userName,
                casUser.displayName);
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            log.error("cas authenticate error, provider={}", provider.getProviderId(), e);
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
    }

    private CasUser validateTicket(SsoProviderConfig provider, String ticket) throws Exception {
        String validateUrl = UriComponentsBuilder.fromHttpUrl(StringUtils.removeEnd(
                provider.getCasServerUrl(), "/") + "/serviceValidate")
            .queryParam("service", provider.getCasServiceUrl())
            .queryParam("ticket", ticket)
            .queryParam("format", "JSON")
            .build()
            .toUriString();
        String body = createRestTemplate(provider).getForObject(validateUrl, String.class);
        if (StringUtils.isBlank(body)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        if (body.trim().startsWith("{")) {
            return parseJson(body);
        }
        return parseXml(body);
    }

    private CasUser parseJson(String body) throws Exception {
        Map<String, Object> response = objectMapper.readValue(body, Map.class);
        Object serviceResponse = response.get("serviceResponse");
        if (!(serviceResponse instanceof Map)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        Object authenticationSuccess = ((Map<?, ?>) serviceResponse).get("authenticationSuccess");
        if (!(authenticationSuccess instanceof Map)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        Map<?, ?> success = (Map<?, ?>) authenticationSuccess;
        String userName = Objects.toString(success.get("user"), null);
        if (StringUtils.isBlank(userName)) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String displayName = userName;
        Object attributes = success.get("attributes");
        if (attributes instanceof Map) {
            Map<?, ?> attributeMap = (Map<?, ?>) attributes;
            for (String key : new String[]{"displayName", "cn", "name"}) {
                Object value = attributeMap.get(key);
                if (Objects.nonNull(value) && StringUtils.isNotBlank(String.valueOf(value))) {
                    displayName = String.valueOf(value);
                    break;
                }
            }
        }
        return new CasUser(userName, displayName);
    }

    private CasUser parseXml(String body) {
        Matcher matcher = USER_PATTERN.matcher(body);
        if (!matcher.find()) {
            throw new ApiException(ErrorCode.SSO_AUTHENTICATE_ERROR);
        }
        String user = new String(matcher.group(1).getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);
        return new CasUser(user, user);
    }

    private RestTemplate createRestTemplate(SsoProviderConfig provider) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Math.max(provider.getConnectTimeoutMs(), 100));
        factory.setReadTimeout(Math.max(provider.getReadTimeoutMs(), 100));
        return new RestTemplate(factory);
    }

    private String getParam(LoginRequest request, String key) {
        if (Objects.isNull(request.getParams())) {
            return null;
        }
        return request.getParams().get(key);
    }

    private static class CasUser {

        private final String userName;

        private final String displayName;

        private CasUser(String userName, String displayName) {
            this.userName = userName;
            this.displayName = displayName;
        }
    }
}
