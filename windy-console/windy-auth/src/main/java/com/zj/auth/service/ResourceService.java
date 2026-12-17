package com.zj.auth.service;

import com.zj.auth.entity.ResourceBind;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.ResourceType;
import com.zj.domain.repository.auth.IResourceCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Objects;

@Slf4j
@Service
public class ResourceService {

    private final IResourceCommandRepository resourceRepository;
    private final UniqueIdService uniqueIdService;
    private final PermissionService permissionService;
    private final IAuthService authService;
    private final IUserQueryRepository userQueryRepository;

    public ResourceService(IResourceCommandRepository resourceRepository, UniqueIdService uniqueIdService,
                           PermissionService permissionService, IAuthService authService,
                           IUserQueryRepository userQueryRepository) {
        this.resourceRepository = resourceRepository;
        this.uniqueIdService = uniqueIdService;
        this.permissionService = permissionService;
        this.authService = authService;
        this.userQueryRepository = userQueryRepository;
    }

    public PageSize<ResourceBO> getResources(Integer page, Integer size) {
        return resourceRepository.getResources(page, size);
    }

    public List<ResourceBO> getAllResources() {
        return resourceRepository.getAllResources();
    }

    public Boolean createResource(ResourceBO resourceBO) {
        if (!Objects.equals(ResourceType.MENU.getType(), resourceBO.getResourceType())) {
            throw new ApiException(ErrorCode.INTERFACE_RESOURCE_READ_ONLY);
        }
        resourceBO.setResourceId(uniqueIdService.getUniqueId());
        return resourceRepository.createResource(resourceBO);
    }

    public Boolean updateResource(String resourceId, ResourceBO resourceBO) {
        ResourceBO existing = resourceRepository.getResource(resourceId);
        if (Objects.nonNull(existing)
                && Objects.equals(ResourceType.URI.getType(), existing.getResourceType())) {
            throw new ApiException(ErrorCode.INTERFACE_RESOURCE_READ_ONLY);
        }
        if (Objects.equals(ResourceType.URI.getType(), resourceBO.getResourceType())) {
            throw new ApiException(ErrorCode.INTERFACE_RESOURCE_READ_ONLY);
        }
        if (Objects.isNull(resourceBO.getResourceType()) && Objects.nonNull(existing)) {
            resourceBO.setResourceType(existing.getResourceType());
        }
        resourceBO.setResourceId(resourceId);
        return resourceRepository.updateResource(resourceBO);
    }

    public Boolean deleteResource(String resourceId) {
        ResourceBO existing = resourceRepository.getResource(resourceId);
        if (Objects.nonNull(existing)
                && Objects.equals(ResourceType.URI.getType(), existing.getResourceType())) {
            throw new ApiException(ErrorCode.INTERFACE_RESOURCE_READ_ONLY);
        }
        boolean resourceBind = resourceRepository.isResourceBind(resourceId);
        if (resourceBind) {
            log.info("resource is bind , can not delete ={}", resourceId);
            throw new ApiException(ErrorCode.RESOURCE_IS_BIND);
        }
        return resourceRepository.deleteResource(resourceId);
    }

    public ResourceBO getResource(String resourceId) {
        return resourceRepository.getResource(resourceId);
    }

    @Transactional
    public Boolean resourceBind(ResourceBind resourceBind) {
        boolean unbindResource = resourceRepository.unbindResource(resourceBind.getRelationId());
        log.info("unbind resource result={}", unbindResource);
        boolean result = resourceRepository.resourceBind(resourceBind.getRelationId(), resourceBind.getResourceIds());
        if (result) {
            permissionService.removeAllAuthCache();
        }
        return result;
    }

    public List<ResourceBO> getRoleResources(String roleId) {
        return resourceRepository.getRoleResources(roleId);
    }

    public List<ResourceBO> getUserMenuList() {
        return resourceRepository.getMenuByUserId(authService.getCurrentUserId());
    }

    /**
     * 当前登录用户拥有的资源（个人角色 + 所在组织角色），用于 API Token 指定资源范围。
     */
    public List<ResourceBO> getCurrentUserResources() {
        String userId = authService.getCurrentUserId();
        UserBO user = userQueryRepository.getUserByUserId(userId);
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        return permissionService.getUserResources(userId, user.getGroupId());
    }
}
