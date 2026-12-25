package com.zj.auth.service;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.interaction.auth.ApiTokenView;
import com.zj.contract.interaction.auth.CreateApiTokenRequest;
import com.zj.contract.interaction.auth.CreateApiTokenResult;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.ApiTokenBO;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IApiTokenCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 用户级 API Token 的签发、查询与吊销。
 *
 * <p>明文形如 {@code wdy_xxx}，仅在创建时返回一次，数据库只保存 SHA-256 摘要；
 * scopeType 为 2 时还需校验指定资源属于用户当前权限范围。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class ApiTokenService {

    private static final String TOKEN_PREFIX = "wdy_";

    private static final int RANDOM_BYTE_LENGTH = 32;

    private static final int SCOPE_ALL = 1;

    private static final int SCOPE_RESOURCES = 2;

    private static final int DEFAULT_EXPIRE_DAYS = 90;

    private static final int MAX_EXPIRE_DAYS = 365;

    private static final long MILLIS_PER_DAY = 24 * 60 * 60 * 1000L;

    private static final int STATUS_NORMAL = 1;

    private static final int STATUS_REVOKED = 0;

    /**
     * 支持的操作粒度，只接受标准 HTTP 方法
     */
    private static final Set<String> SUPPORTED_OPERATES = new LinkedHashSet<>(Arrays.asList(
        "GET", "POST", "PUT", "DELETE", "PATCH", "HEAD", "OPTIONS"));

    private final SecureRandom secureRandom = new SecureRandom();

    private final IApiTokenCommandRepository apiTokenRepository;

    private final IUserQueryRepository userQueryRepository;

    private final PermissionService permissionService;

    private final IAuthService authService;

    public ApiTokenService(IApiTokenCommandRepository apiTokenRepository,
        IUserQueryRepository userQueryRepository, PermissionService permissionService,
        IAuthService authService) {
        this.apiTokenRepository = apiTokenRepository;
        this.userQueryRepository = userQueryRepository;
        this.permissionService = permissionService;
        this.authService = authService;
    }

    /**
     * 创建 token，明文只在返回值中出现一次。
     */
    public CreateApiTokenResult createToken(CreateApiTokenRequest request) {
        String userId = getCurrentUserId();
        UserBO user = userQueryRepository.getUserByUserId(userId);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }

        int scopeType = resolveScopeType(request.getScopeType());
        String scopeResources = null;
        if (Objects.equals(SCOPE_RESOURCES, scopeType)) {
            scopeResources = resolveScopeResources(user, request.getResourceIds());
        }
        String scopeOperate = normalizeScopeOperates(request.getScopeOperates());

        String token = generateToken();
        long now = System.currentTimeMillis();
        ApiTokenBO apiToken = new ApiTokenBO();
        apiToken.setTokenId(UUID.randomUUID().toString().replace("-", ""));
        apiToken.setUserId(userId);
        apiToken.setTokenName(StringUtils.isBlank(request.getTokenName()) ? "api-token"
            : request.getTokenName());
        apiToken.setTokenHash(DigestUtils.sha256Hex(token));
        apiToken.setScopeType(scopeType);
        apiToken.setScopeResources(scopeResources);
        apiToken.setScopeOperate(scopeOperate);
        apiToken.setExpireTime(now + resolveExpireDays(request.getExpireDays()) * MILLIS_PER_DAY);
        apiToken.setStatus(STATUS_NORMAL);
        apiToken.setCreateTime(now);
        apiTokenRepository.createToken(apiToken);

        CreateApiTokenResult result = new CreateApiTokenResult();
        result.setTokenId(apiToken.getTokenId());
        result.setToken(token);
        result.setExpireTime(apiToken.getExpireTime());
        log.info("api token is created, userId={} tokenId={}", userId, apiToken.getTokenId());
        return result;
    }

    /**
     * 查询当前用户的 token 列表，不包含明文与摘要。
     */
    public List<ApiTokenView> getTokens() {
        String userId = getCurrentUserId();
        List<ApiTokenBO> tokens = apiTokenRepository.getTokensByUserId(userId);
        if (CollectionUtils.isEmpty(tokens)) {
            return new ArrayList<>();
        }
        return tokens.stream().map(this::toView).collect(Collectors.toList());
    }

    /**
     * 吊销当前用户的 token，仅允许操作本人 token。
     */
    public Boolean revokeToken(String tokenId) {
        String userId = getCurrentUserId();
        ApiTokenBO apiToken = apiTokenRepository.getTokenByTokenId(tokenId);
        if (Objects.isNull(apiToken)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        if (!Objects.equals(apiToken.getUserId(), userId)) {
            log.info("user try to revoke token of others, current={} owner={}", userId,
                apiToken.getUserId());
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
        apiToken.setStatus(STATUS_REVOKED);
        return apiTokenRepository.updateToken(apiToken);
    }

    /**
     * 删除当前用户的 token 记录，仅允许操作本人 token；正在使用中的 token 需先吊销再删除。
     */
    public Boolean deleteToken(String tokenId) {
        String userId = getCurrentUserId();
        ApiTokenBO apiToken = apiTokenRepository.getTokenByTokenId(tokenId);
        if (Objects.isNull(apiToken)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        if (!Objects.equals(apiToken.getUserId(), userId)) {
            log.info("user try to delete token of others, current={} owner={}", userId,
                apiToken.getUserId());
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
        checkTokenRevokedBeforeDelete(apiToken);
        log.info("api token is deleted, userId={} tokenId={}", userId, tokenId);
        return apiTokenRepository.deleteToken(tokenId);
    }

    /**
     * 管理员查询全员 token 列表，userId 为空时返回全量，不包含明文与摘要。
     */
    public List<ApiTokenView> getAllTokens(String userId) {
        List<ApiTokenBO> tokens = apiTokenRepository.getAllTokens(StringUtils.trimToNull(userId));
        if (CollectionUtils.isEmpty(tokens)) {
            return new ArrayList<>();
        }
        Map<String, String> userNames = new HashMap<>();
        return tokens.stream().map(token -> {
            ApiTokenView view = toView(token);
            view.setUserId(token.getUserId());
            view.setUserName(userNames.computeIfAbsent(token.getUserId(),
                this::resolveUserName));
            return view;
        }).collect(Collectors.toList());
    }

    /**
     * 管理员吊销任意用户的 token，不受 token 归属限制。
     */
    public Boolean revokeTokenAsAdmin(String tokenId) {
        ApiTokenBO apiToken = apiTokenRepository.getTokenByTokenId(tokenId);
        if (Objects.isNull(apiToken)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        apiToken.setStatus(STATUS_REVOKED);
        return apiTokenRepository.updateToken(apiToken);
    }

    /**
     * 管理员删除任意用户的 token 记录，不受 token 归属限制；正在使用中的 token 需先吊销再删除。
     */
    public Boolean deleteTokenAsAdmin(String tokenId) {
        ApiTokenBO apiToken = apiTokenRepository.getTokenByTokenId(tokenId);
        if (Objects.isNull(apiToken)) {
            throw new ApiException(ErrorCode.API_TOKEN_INVALID);
        }
        checkTokenRevokedBeforeDelete(apiToken);
        log.info("api token is deleted by admin, actorId={} tokenId={}",
            authService.getCurrentUserId(), tokenId);
        return apiTokenRepository.deleteToken(tokenId);
    }

    /**
     * 正在使用中（未吊销）的 token 不允许直接删除，必须先吊销。
     */
    private void checkTokenRevokedBeforeDelete(ApiTokenBO apiToken) {
        if (Objects.equals(STATUS_NORMAL, apiToken.getStatus())) {
            throw new ApiException(ErrorCode.API_TOKEN_DELETE_REQUIRES_REVOKE);
        }
    }

    private String resolveUserName(String userId) {
        if (StringUtils.isBlank(userId)) {
            return null;
        }
        UserBO user = userQueryRepository.getUserByUserId(userId);
        if (Objects.isNull(user)) {
            return null;
        }
        return StringUtils.isNotBlank(user.getNickName()) ? user.getNickName()
            : user.getUserName();
    }

    private String getCurrentUserId() {
        String userId = authService.getCurrentUserId();
        if (StringUtils.isBlank(userId)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        return userId;
    }

    private int resolveScopeType(Integer scopeType) {
        if (Objects.isNull(scopeType)) {
            return SCOPE_ALL;
        }
        if (!Objects.equals(SCOPE_ALL, scopeType) && !Objects.equals(SCOPE_RESOURCES, scopeType)) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        return scopeType;
    }

    private int resolveExpireDays(Integer expireDays) {
        if (Objects.isNull(expireDays)) {
            return DEFAULT_EXPIRE_DAYS;
        }
        if (expireDays <= 0 || expireDays > MAX_EXPIRE_DAYS) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        return expireDays;
    }

    /**
     * 规范化操作范围：统一大写、去重并校验合法性；空列表表示不限制。
     */
    private String normalizeScopeOperates(List<String> scopeOperates) {
        if (CollectionUtils.isEmpty(scopeOperates)) {
            return null;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String operate : scopeOperates) {
            if (StringUtils.isBlank(operate)) {
                continue;
            }
            String method = operate.trim().toUpperCase(Locale.ROOT);
            if (!SUPPORTED_OPERATES.contains(method)) {
                throw new ApiException(ErrorCode.API_TOKEN_OPERATE_INVALID);
            }
            normalized.add(method);
        }
        return normalized.isEmpty() ? null : String.join(",", normalized);
    }

    /**
     * 校验指定资源确实属于用户当前权限，防止创建超出用户权限的 token。
     */
    private String resolveScopeResources(UserBO user, List<String> resourceIds) {
        if (CollectionUtils.isEmpty(resourceIds)) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        Set<String> ownedResourceIds = permissionService.getUserResources(user.getUserId(),
                user.getGroupId()).stream()
            .map(ResourceBO::getResourceId)
            .filter(Objects::nonNull)
            .collect(Collectors.toSet());
        List<String> invalidResourceIds = resourceIds.stream()
            .filter(resourceId -> !ownedResourceIds.contains(resourceId))
            .collect(Collectors.toList());
        if (!invalidResourceIds.isEmpty()) {
            log.info("api token scope contains invalid resources, userId={} resources={}",
                user.getUserId(), invalidResourceIds);
            throw new ApiException(ErrorCode.USER_NOT_HAVE_PERMISSION);
        }
        return String.join(",", resourceIds);
    }

    private String generateToken() {
        byte[] tokenBytes = new byte[RANDOM_BYTE_LENGTH];
        secureRandom.nextBytes(tokenBytes);
        StringBuilder tokenBuilder = new StringBuilder(TOKEN_PREFIX);
        for (byte tokenByte : tokenBytes) {
            tokenBuilder.append(Character.forDigit((tokenByte >> 4) & 0xF, 16));
            tokenBuilder.append(Character.forDigit(tokenByte & 0xF, 16));
        }
        return tokenBuilder.toString();
    }

    private List<String> parseScopeOperates(String scopeOperate) {
        if (StringUtils.isBlank(scopeOperate)) {
            return new ArrayList<>();
        }
        return new ArrayList<>(Arrays.asList(scopeOperate.split(",")));
    }

    private ApiTokenView toView(ApiTokenBO apiToken) {
        ApiTokenView view = new ApiTokenView();
        view.setTokenId(apiToken.getTokenId());
        view.setTokenName(apiToken.getTokenName());
        view.setScopeType(apiToken.getScopeType());
        if (Objects.equals(SCOPE_RESOURCES, apiToken.getScopeType())
            && StringUtils.isNotBlank(apiToken.getScopeResources())) {
            view.setResourceIds(new ArrayList<>(Arrays.asList(apiToken.getScopeResources().split(","))));
        }
        view.setScopeOperates(parseScopeOperates(apiToken.getScopeOperate()));
        view.setExpireTime(apiToken.getExpireTime());
        view.setStatus(apiToken.getStatus());
        view.setCreateTime(apiToken.getCreateTime());
        view.setLastUsedTime(apiToken.getLastUsedTime());
        return view;
    }
}
