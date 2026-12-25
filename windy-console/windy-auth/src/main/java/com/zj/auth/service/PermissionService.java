package com.zj.auth.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.zj.auth.cache.CacheClient;
import com.zj.auth.entity.AuthPaths;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.common.permission.PermissionPoint;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.repository.auth.IResourceQueryRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;

@Service
public class PermissionService {

    /**
     * 权限缓存全局版本号：任何权限变更只需递增版本，所有节点的旧缓存键自动失效
     */
    private static final String VERSION_KEY = "perm:version";

    private static final String RESOURCE_KEY_PREFIX = "perm:res:";

    private static final long RESOURCE_CACHE_TTL_SECONDS = 3600;

    private static final TypeReference<List<ResourceBO>> RESOURCE_LIST_TYPE =
        new TypeReference<List<ResourceBO>>() {
        };

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();

    private final IResourceQueryRepository resourceRepository;

    private final CacheClient cacheClient;

    public PermissionService(IResourceQueryRepository resourceRepository, CacheClient cacheClient) {
        this.resourceRepository = resourceRepository;
        this.cacheClient = cacheClient;
    }

    public void removeUserCache(String userId) {
        cacheClient.increment(VERSION_KEY, 1);
    }

    public void removeAllAuthCache() {
        cacheClient.increment(VERSION_KEY, 1);
    }

    public boolean isInWhiteList(String uri) {
        return AuthPaths.WHITE_LIST.stream().anyMatch(whiteUri -> antPathMatcher.match(whiteUri, uri));
    }

    /**
     * 个人接口只要求登录态，不再校验资源权限
     */
    public boolean isPersonalApi(String uri) {
        return AuthPaths.PERSONAL_APIS.stream()
            .anyMatch(personalUri -> antPathMatcher.match(personalUri, uri));
    }

    /**
     * 凭证与会话管理接口仅允许 Web 会话访问
     */
    public boolean isWebSessionOnlyApi(String uri) {
        return AuthPaths.WEB_SESSION_ONLY_APIS.stream()
            .anyMatch(sessionOnlyUri -> antPathMatcher.match(sessionOnlyUri, uri));
    }

    /**
     * 获取用户当前可访问的全部资源，包含个人资源与所在组织资源。
     */
    public List<ResourceBO> getUserResources(String userId, String groupId) {
        Map<String, ResourceBO> resources = new LinkedHashMap<>();
        collectResources(resources, getResourcesFromCache(userId));
        if (StringUtils.isNotBlank(groupId)) {
            collectResources(resources, getResourcesFromCache(groupId));
        }
        return new ArrayList<>(resources.values());
    }

    public List<ResourceBO> getUserResources(UserSession userSession) {
        if (Objects.isNull(userSession) || Objects.isNull(userSession.getUserBO())) {
            return new ArrayList<>();
        }
        return getUserResources(userSession.getUserId(), userSession.getUserBO().getGroupId());
    }

    /**
     * 判断资源集合中是否存在匹配当前请求的资源。
     */
    public boolean matchResources(Collection<ResourceBO> resources, String requestUri, String operate) {
        if (CollectionUtils.isEmpty(resources) || StringUtils.isBlank(requestUri)) {
            return false;
        }
        return resources.stream().anyMatch(resource -> StringUtils.isNotBlank(resource.getContent())
                && antPathMatcher.match(resource.getContent(), requestUri)
                && (Objects.equals(resource.getOperate(), Constants.ANY_OPERATE)
                || Objects.equals(operate, resource.getOperate())));
    }

    /**
     * 判断资源集合中是否授予了指定权限点。
     */
    public boolean matchPermission(Collection<ResourceBO> resources, PermissionPoint permissionPoint) {
        if (CollectionUtils.isEmpty(resources) || Objects.isNull(permissionPoint)
                || StringUtils.isBlank(permissionPoint.getCode())) {
            return false;
        }
        return resources.stream().anyMatch(resource -> Objects.nonNull(resource)
                && StringUtils.isNotBlank(resource.getContent())
                && Objects.equals(resource.getContent(), permissionPoint.getCode())
                && Objects.equals(resource.getOperate(), Constants.ANY_OPERATE));
    }

    private void collectResources(Map<String, ResourceBO> resources, List<ResourceBO> source) {
        if (CollectionUtils.isEmpty(source)) {
            return;
        }
        source.forEach(resource -> resources.putIfAbsent(resource.getResourceId(), resource));
    }

    private List<ResourceBO> getResourcesFromCache(String id) {
        String cacheKey = RESOURCE_KEY_PREFIX + getVersion() + ":" + id;
        List<ResourceBO> cached = cacheClient.get(cacheKey, RESOURCE_LIST_TYPE);
        if (Objects.nonNull(cached)) {
            return cached;
        }
        List<ResourceBO> resources = resourceRepository.getResourceByUserId(id);
        if (Objects.isNull(resources)) {
            resources = Collections.emptyList();
        }
        cacheClient.set(cacheKey, resources, RESOURCE_CACHE_TTL_SECONDS);
        return resources;
    }

    private long getVersion() {
        try {
            Long version = cacheClient.get(VERSION_KEY, Long.class);
            return Objects.isNull(version) ? 0L : version;
        } catch (Exception e) {
            return 0L;
        }
    }
}
