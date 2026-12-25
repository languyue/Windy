package com.zj.auth.token;

import com.zj.auth.entity.UserSession;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * API Token 校验器。
 *
 * <p>token 明文形如 {@code wdy_xxx}，数据库只保存 SHA-256 摘要，
 * 校验时按摘要定位记录并检查状态与过期时间，吊销即时生效。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class ApiTokenVerifier implements TokenVerifier {

    /**
     * 最近使用时间的更新间隔，避免每次请求都写库
     */
    private static final long LAST_USED_UPDATE_INTERVAL = 60 * 1000L;

    private static final Integer STATUS_NORMAL = 1;

    private static final Integer SCOPE_RESOURCES = 2;

    private final IApiTokenCommandRepository apiTokenRepository;

    private final IUserQueryRepository userQueryRepository;

    public ApiTokenVerifier(IApiTokenCommandRepository apiTokenRepository,
        IUserQueryRepository userQueryRepository) {
        this.apiTokenRepository = apiTokenRepository;
        this.userQueryRepository = userQueryRepository;
    }

    @Override
    public TokenType type() {
        return TokenType.API_TOKEN;
    }

    @Override
    public UserSession verify(String token) {
        if (StringUtils.isBlank(token)) {
            return null;
        }
        ApiTokenBO apiToken = apiTokenRepository.getTokenByHash(DigestUtils.sha256Hex(token));
        if (Objects.isNull(apiToken)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        if (!Objects.equals(STATUS_NORMAL, apiToken.getStatus())) {
            throw new ApiException(ErrorCode.API_TOKEN_REVOKED);
        }
        if (Objects.nonNull(apiToken.getExpireTime())
            && System.currentTimeMillis() > apiToken.getExpireTime()) {
            throw new ApiException(ErrorCode.API_TOKEN_EXPIRED);
        }

        UserBO user = userQueryRepository.getUserByUserId(apiToken.getUserId());
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        if (Objects.equals(UserStatus.DISABLE.getType(), user.getStatus())) {
            throw new ApiException(ErrorCode.USER_WAS_BLOCKED);
        }

        refreshLastUsedTime(apiToken);
        return buildSession(user, token, apiToken);
    }

    private void refreshLastUsedTime(ApiTokenBO apiToken) {
        long now = System.currentTimeMillis();
        if (Objects.isNull(apiToken.getLastUsedTime())
            || now - apiToken.getLastUsedTime() > LAST_USED_UPDATE_INTERVAL) {
            try {
                apiTokenRepository.updateLastUsedTime(apiToken.getTokenId(), now);
            } catch (Exception e) {
                log.warn("update api token last used time error, token={}", apiToken.getTokenId(), e);
            }
        }
    }

    private UserSession buildSession(UserBO user, String token, ApiTokenBO apiToken) {
        UserSession session = new UserSession(user);
        session.setToken(token);
        session.setTokenType(TokenType.API_TOKEN);
        session.setExpireTime(apiToken.getExpireTime());
        session.setScopeResources(parseScopeResources(apiToken));
        session.setScopeOperates(parseScopeOperates(apiToken));
        session.setTokenId(apiToken.getTokenId());
        session.setTokenName(apiToken.getTokenName());
        return session;
    }

    private List<String> parseScopeOperates(ApiTokenBO apiToken) {
        if (StringUtils.isBlank(apiToken.getScopeOperate())) {
            return null;
        }
        return new ArrayList<>(Arrays.asList(apiToken.getScopeOperate().split(",")));
    }

    private List<String> parseScopeResources(ApiTokenBO apiToken) {
        if (!Objects.equals(SCOPE_RESOURCES, apiToken.getScopeType())
            || StringUtils.isBlank(apiToken.getScopeResources())) {
            return null;
        }
        return new ArrayList<>(Arrays.stream(apiToken.getScopeResources().split(","))
            .map(String::trim)
            .filter(StringUtils::isNotBlank)
            .collect(Collectors.toList()));
    }
}
