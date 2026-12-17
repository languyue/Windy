package com.zj.auth.permission;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.entity.Constants;
import com.zj.auth.service.PermissionService;
import com.zj.common.permission.PermissionPoint;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.enums.ResourceType;
import com.zj.domain.repository.auth.IResourceCommandRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 权限点资源表的启动同步。
 *
 * @author guyuelan
 */
public class PermissionPointResourceSyncerTest {

  private IResourceCommandRepository resourceRepository;

  private PermissionService permissionService;

  private PermissionPointResourceSyncer syncer;

  @BeforeEach
  void setUp() {
    resourceRepository = mock(IResourceCommandRepository.class);
    permissionService = mock(PermissionService.class);
    syncer = new PermissionPointResourceSyncer(resourceRepository, permissionService);
  }

  @Test
  void shouldCreateMissingPermissionPointsWithDeterministicIds() {
    when(resourceRepository.getAllResources()).thenReturn(Collections.emptyList());

    syncer.sync();

    ArgumentCaptor<ResourceBO> captor = ArgumentCaptor.forClass(ResourceBO.class);
    verify(resourceRepository, times(PermissionPoint.values().length)).createResource(captor.capture());
    ResourceBO authRead = captor.getAllValues().stream()
        .filter(resource -> "auth:read".equals(resource.getContent()))
        .findFirst()
        .orElse(null);
    assertNotNull(authRead);
    assertEquals(PermissionPointResourceSyncer.resourceId(PermissionPoint.AUTH_READ),
        authRead.getResourceId());
    assertTrue(authRead.getResourceId().startsWith("perm:"));
    assertEquals(ResourceType.URI.getType(), authRead.getResourceType());
    assertEquals(Constants.ANY_OPERATE, authRead.getOperate());
    assertEquals("用户角色-查看", authRead.getResourceName());
    verify(permissionService).removeAllAuthCache();
  }

  @Test
  void shouldRefreshStaleMetadataAndKeepUnchangedPointsUntouched() {
    List<ResourceBO> existing = new ArrayList<>();
    for (PermissionPoint point : PermissionPoint.values()) {
      existing.add(resource(point, point.getName()));
    }
    existing.get(0).setResourceName("旧名称");
    when(resourceRepository.getAllResources()).thenReturn(existing);

    syncer.sync();

    ArgumentCaptor<ResourceBO> captor = ArgumentCaptor.forClass(ResourceBO.class);
    verify(resourceRepository, times(1)).updateResource(captor.capture());
    assertEquals(PermissionPoint.values()[0].getName(),
        captor.getValue().getResourceName());
    verify(resourceRepository, never()).createResource(any());
    verify(permissionService).removeAllAuthCache();
  }

  @Test
  void shouldNotWriteWhenEverythingMatches() {
    List<ResourceBO> existing = new ArrayList<>();
    for (PermissionPoint point : PermissionPoint.values()) {
      existing.add(resource(point, point.getName()));
    }
    when(resourceRepository.getAllResources()).thenReturn(existing);

    syncer.sync();

    verify(resourceRepository, never()).createResource(any());
    verify(resourceRepository, never()).updateResource(any());
    verify(resourceRepository, never()).deleteResource(any());
    verify(permissionService, never()).removeAllAuthCache();
  }

  @Test
  void shouldDeleteObsoleteManagedResourcesAndTheirRoleBindings() {
    List<ResourceBO> existing = new ArrayList<>();
    for (PermissionPoint point : PermissionPoint.values()) {
      existing.add(resource(point, point.getName()));
    }
    ResourceBO obsolete = new ResourceBO();
    obsolete.setResourceId("perm:obsolete-point");
    obsolete.setResourceType(ResourceType.URI.getType());
    obsolete.setContent("old:read");
    obsolete.setOperate(Constants.ANY_OPERATE);
    existing.add(obsolete);
    when(resourceRepository.getAllResources()).thenReturn(existing);

    syncer.sync();

    verify(resourceRepository).deleteResourceBindByResourceId("perm:obsolete-point");
    verify(resourceRepository).deleteResource("perm:obsolete-point");
  }

  private static ResourceBO resource(PermissionPoint point, String name) {
    ResourceBO resource = new ResourceBO();
    resource.setResourceId(PermissionPointResourceSyncer.resourceId(point));
    resource.setResourceName(name);
    resource.setContent(point.getCode());
    resource.setOperate(Constants.ANY_OPERATE);
    resource.setResourceType(ResourceType.URI.getType());
    resource.setSortOrder(point.getSortOrder());
    resource.setVisible(true);
    return resource;
  }
}
