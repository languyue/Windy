package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.auth.entity.ResourceBind;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.ResourceType;
import com.zj.domain.repository.auth.IResourceCommandRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 资源管理中接口权限点只读约束。
 *
 * @author guyuelan
 */
public class ResourceServiceTest {

  private IResourceCommandRepository resourceRepository;

  private UniqueIdService uniqueIdService;

  private PermissionService permissionService;

  private IAuthService authService;

  private IUserQueryRepository userQueryRepository;

  private ResourceService resourceService;

  @BeforeEach
  void setUp() {
    resourceRepository = mock(IResourceCommandRepository.class);
    uniqueIdService = mock(UniqueIdService.class);
    permissionService = mock(PermissionService.class);
    authService = mock(IAuthService.class);
    userQueryRepository = mock(IUserQueryRepository.class);
    resourceService = new ResourceService(resourceRepository, uniqueIdService, permissionService,
        authService, userQueryRepository);
  }

  @Test
  void createInterfaceResourceShouldBeRejected() {
    ResourceBO resource = new ResourceBO();
    resource.setResourceType(ResourceType.URI.getType());

    ApiException exception = assertThrows(ApiException.class,
        () -> resourceService.createResource(resource));

    assertEquals(ErrorCode.INTERFACE_RESOURCE_READ_ONLY.getCode(), exception.getCode());
    verify(resourceRepository, never()).createResource(any());
  }

  @Test
  void createMenuResourceShouldWork() {
    ResourceBO resource = new ResourceBO();
    resource.setResourceName("测试菜单");
    resource.setResourceType(ResourceType.MENU.getType());
    when(uniqueIdService.getUniqueId()).thenReturn("m1");
    when(resourceRepository.createResource(any())).thenReturn(true);

    assertTrue(resourceService.createResource(resource));
    assertEquals("m1", resource.getResourceId());
  }

  @Test
  void updateOrDeleteInterfaceResourceShouldBeRejected() {
    ResourceBO interfaceResource = new ResourceBO();
    interfaceResource.setResourceId("p1");
    interfaceResource.setResourceType(ResourceType.URI.getType());
    when(resourceRepository.getResource("p1")).thenReturn(interfaceResource);

    ApiException updateException = assertThrows(ApiException.class,
        () -> resourceService.updateResource("p1", new ResourceBO()));
    assertEquals(ErrorCode.INTERFACE_RESOURCE_READ_ONLY.getCode(), updateException.getCode());

    ApiException deleteException = assertThrows(ApiException.class,
        () -> resourceService.deleteResource("p1"));
    assertEquals(ErrorCode.INTERFACE_RESOURCE_READ_ONLY.getCode(), deleteException.getCode());
    verify(resourceRepository, never()).updateResource(any());
    verify(resourceRepository, never()).deleteResource(any());
  }

  @Test
  void menuResourceShouldRemainEditableAndDeletable() {
    ResourceBO menu = new ResourceBO();
    menu.setResourceId("m1");
    menu.setResourceType(ResourceType.MENU.getType());
    when(resourceRepository.getResource("m1")).thenReturn(menu);
    when(resourceRepository.updateResource(any())).thenReturn(true);
    when(resourceRepository.deleteResource("m1")).thenReturn(true);

    ResourceBO update = new ResourceBO();
    update.setResourceName("新名称");
    assertTrue(resourceService.updateResource("m1", update));
    assertEquals(ResourceType.MENU.getType(), update.getResourceType());
    assertTrue(resourceService.deleteResource("m1"));
  }

  @Test
  void bindMutationShouldBeRejectedForMenuToInterfaceConversion() {
    ResourceBO menu = new ResourceBO();
    menu.setResourceId("m1");
    menu.setResourceType(ResourceType.MENU.getType());
    when(resourceRepository.getResource("m1")).thenReturn(menu);
    ResourceBO payload = new ResourceBO();
    payload.setResourceType(ResourceType.URI.getType());

    ApiException exception = assertThrows(ApiException.class,
        () -> resourceService.updateResource("m1", payload));

    assertEquals(ErrorCode.INTERFACE_RESOURCE_READ_ONLY.getCode(), exception.getCode());
    verify(resourceRepository, never()).updateResource(any());
  }

  @Test
  void currentUserResourcesShouldOnlyUseUserAndGroupScope() {
    UserBO user = new UserBO();
    user.setUserId("u1");
    user.setGroupId("g1");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(userQueryRepository.getUserByUserId("u1")).thenReturn(user);
    ResourceBO resource = new ResourceBO();
    resource.setResourceId("r1");
    when(permissionService.getUserResources("u1", "g1"))
        .thenReturn(Collections.singletonList(resource));

    List<ResourceBO> resources = resourceService.getCurrentUserResources();

    assertEquals(1, resources.size());
    assertEquals("r1", resources.get(0).getResourceId());
    verify(permissionService).getUserResources("u1", "g1");
  }

  @Test
  void menuResourceBindShouldStillWork() {
    ResourceBind bind = new ResourceBind();
    bind.setRelationId("role1");
    bind.setResourceIds(java.util.Collections.singletonList("p1"));
    when(resourceRepository.unbindResource("role1")).thenReturn(true);
    when(resourceRepository.resourceBind("role1", bind.getResourceIds())).thenReturn(true);

    assertTrue(resourceService.resourceBind(bind));
    verify(resourceRepository).resourceBind("role1", bind.getResourceIds());
  }
}
