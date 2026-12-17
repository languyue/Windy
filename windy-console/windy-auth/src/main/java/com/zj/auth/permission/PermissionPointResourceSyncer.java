package com.zj.auth.permission;

import com.zj.auth.entity.Constants;
import com.zj.auth.service.PermissionService;
import com.zj.common.permission.PermissionPoint;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.enums.ResourceType;
import com.zj.domain.repository.auth.IResourceCommandRepository;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.codec.digest.DigestUtils;
import org.apache.commons.collections4.CollectionUtils;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 启动时将代码声明的权限点同步到资源表，作为角色授权视图的数据来源。
 *
 * <p>权限点资源的 resourceId 由权限点编码确定性生成并以 {@code perm:} 开头，
 * 重启或升级后角色绑定关系不会丢失；已从代码中移除的权限点会被清理。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class PermissionPointResourceSyncer {

    static final String MANAGED_RESOURCE_PREFIX = "perm:";

    private static final String RESOURCE_ID_SEED = "windy-permission:";

    private final IResourceCommandRepository resourceRepository;

    private final PermissionService permissionService;

    public PermissionPointResourceSyncer(IResourceCommandRepository resourceRepository,
        PermissionService permissionService) {
        this.resourceRepository = resourceRepository;
        this.permissionService = permissionService;
    }

    @EventListener(ContextRefreshedEvent.class)
    public void onContextRefreshed() {
        try {
            sync();
        } catch (Exception e) {
            log.error("sync permission point resources failed", e);
        }
    }

    /**
     * 新增缺失权限点、刷新已有权限点元数据，并清理已从代码中移除的权限点。
     */
    public void sync() {
        List<ResourceBO> existingResources = resourceRepository.getAllResources();
        Map<String, ResourceBO> resourceMap = new HashMap<>();
        if (CollectionUtils.isNotEmpty(existingResources)) {
            existingResources.stream()
                .filter(resource -> Objects.nonNull(resource.getResourceId()))
                .forEach(resource -> resourceMap.put(resource.getResourceId(), resource));
        }
        long now = System.currentTimeMillis();
        Set<String> managedIds = new HashSet<>();
        boolean changed = false;
        for (PermissionPoint point : PermissionPoint.values()) {
            String resourceId = resourceId(point);
            managedIds.add(resourceId);
            ResourceBO existing = resourceMap.get(resourceId);
            if (Objects.isNull(existing)) {
                resourceRepository.createResource(buildResource(point, resourceId, now));
                changed = true;
                continue;
            }
            if (refreshResource(existing, point, now)) {
                resourceRepository.updateResource(existing);
                changed = true;
            }
        }
        for (ResourceBO resource : resourceMap.values()) {
            String resourceId = resource.getResourceId();
            if (Objects.nonNull(resourceId)
                && resourceId.startsWith(MANAGED_RESOURCE_PREFIX)
                && !managedIds.contains(resourceId)) {
                resourceRepository.deleteResourceBindByResourceId(resourceId);
                resourceRepository.deleteResource(resourceId);
                changed = true;
            }
        }
        if (changed) {
            permissionService.removeAllAuthCache();
            log.info("permission point resources synced, points={}", PermissionPoint.values().length);
        }
    }

    static String resourceId(PermissionPoint point) {
        return MANAGED_RESOURCE_PREFIX + DigestUtils.md5Hex(RESOURCE_ID_SEED + point.getCode());
    }

    private ResourceBO buildResource(PermissionPoint point, String resourceId, long now) {
        ResourceBO resource = new ResourceBO();
        resource.setResourceId(resourceId);
        resource.setResourceName(point.getName());
        resource.setParentId(null);
        resource.setSortOrder(point.getSortOrder());
        resource.setContent(point.getCode());
        resource.setOperate(Constants.ANY_OPERATE);
        resource.setResourceType(ResourceType.URI.getType());
        resource.setVisible(true);
        resource.setIcon(null);
        resource.setCreateTime(now);
        resource.setUpdateTime(now);
        return resource;
    }

    private boolean refreshResource(ResourceBO resource, PermissionPoint point, long now) {
        boolean changed = false;
        if (!Objects.equals(resource.getResourceName(), point.getName())) {
            resource.setResourceName(point.getName());
            changed = true;
        }
        if (!Objects.equals(resource.getContent(), point.getCode())) {
            resource.setContent(point.getCode());
            changed = true;
        }
        if (!Objects.equals(resource.getOperate(), Constants.ANY_OPERATE)) {
            resource.setOperate(Constants.ANY_OPERATE);
            changed = true;
        }
        if (!Objects.equals(resource.getResourceType(), ResourceType.URI.getType())) {
            resource.setResourceType(ResourceType.URI.getType());
            changed = true;
        }
        if (!Objects.equals(resource.getSortOrder(), point.getSortOrder())) {
            resource.setSortOrder(point.getSortOrder());
            changed = true;
        }
        if (Objects.nonNull(resource.getParentId())) {
            resource.setParentId(null);
            changed = true;
        }
        if (!resource.isVisible()) {
            resource.setVisible(true);
            changed = true;
        }
        if (changed) {
            resource.setUpdateTime(now);
        }
        return changed;
    }
}
