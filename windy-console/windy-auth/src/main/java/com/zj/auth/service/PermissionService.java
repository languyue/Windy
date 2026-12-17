package com.zj.auth.service;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.common.permission.PermissionPoint;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.repository.auth.IResourceQueryRepository;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;
import org.springframework.util.AntPathMatcher;

@Service
public class PermissionService {

    LoadingCache<String, List<ResourceBO>> cacheLoader = CacheBuilder.newBuilder()
            .expireAfterWrite(1, TimeUnit.HOURS)
            .build(new CacheLoader<String, List<ResourceBO>>() {
                @Override
                public List<ResourceBO> load(String userId) {
                    return resourceRepository.getResourceByUserId(userId);
                }
            });

    private final List<String> whiteList = new ArrayList<>();

    /**
     * 登录后即可访问的个人接口，不参与资源鉴权
     */
    private final List<String> personalApiList = new ArrayList<>();

    /**
     * 凭证管理接口，只能由 Web 会话访问；API Token 不得修改密码或管理 token，
     * 避免受限 token 自我增殖为全权 token。
     */
    private final List<String> webSessionOnlyApiList = new ArrayList<>();

    private final AntPathMatcher antPathMatcher = new AntPathMatcher();

    private final IResourceQueryRepository resourceRepository;

    public PermissionService(IResourceQueryRepository resourceRepository) {
        this.resourceRepository = resourceRepository;
        whiteList.add(Constants.USER_LOGIN_URL);
        whiteList.add(Constants.USER_LOGOUT_URL);
        whiteList.add("/");
        whiteList.add("/logo.svg");
        whiteList.add("/login");
        whiteList.add("/v1/devops/system/version");
        whiteList.add("/v1/devops/pipeline/web/hook");
        whiteList.add(Constants.SSO_API_PREFIX + "/**");
        whiteList.add("/css/**");
        whiteList.add("/js/**");
        whiteList.add("/img/**");
        whiteList.add("/fonts/**");
        whiteList.add("/media/**");
        whiteList.add( "/static/**");
        personalApiList.add(Constants.USER_DETAIL_URL);
        personalApiList.add(Constants.USER_LOGOUT_URL);
        personalApiList.add(Constants.USER_PASSWORD_URL_PATTERN);
        personalApiList.add(Constants.USER_MENU_URL);
        personalApiList.add(Constants.USER_QUERY_URL);
        personalApiList.add(Constants.USER_RESOURCES_URL);
        personalApiList.add(Constants.GROUP_USER_TREE_URL);
        personalApiList.add(Constants.API_TOKEN_API_PREFIX + "/**");
        webSessionOnlyApiList.add(Constants.USER_PASSWORD_URL_PATTERN);
        webSessionOnlyApiList.add(Constants.API_TOKEN_API_PREFIX + "/**");
    }

    public void removeUserCache(String userId) {
        cacheLoader.invalidate(userId);
    }

    public void removeAllAuthCache() {
        cacheLoader.invalidateAll();
    }

    public boolean isInWhiteList(String uri) {
        return whiteList.stream().anyMatch(whiteUri -> antPathMatcher.match(whiteUri, uri));
    }

    /**
     * 个人接口只要求登录态，不再校验资源权限
     */
    public boolean isPersonalApi(String uri) {
        return personalApiList.stream().anyMatch(personalUri -> antPathMatcher.match(personalUri, uri));
    }

    /**
     * 凭证管理接口仅允许 Web 会话访问
     */
    public boolean isWebSessionOnlyApi(String uri) {
        return webSessionOnlyApiList.stream()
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

    private List<ResourceBO> getResourcesFromCache(String userId) {
        return cacheLoader.getUnchecked(userId);
    }
}
