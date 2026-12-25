package com.zj.auth.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import com.zj.auth.cache.MemoryCacheClient;
import com.zj.auth.entity.Constants;
import com.zj.common.permission.PermissionPoint;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.repository.auth.IResourceQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 个人接口与权限点匹配规则。
 *
 * @author guyuelan
 */
public class PermissionServiceTest {

  private PermissionService permissionService;

  @BeforeEach
  void setUp() {
    permissionService = new PermissionService(mock(IResourceQueryRepository.class),
        new MemoryCacheClient(1000));
  }

  @Test
  void loginPersonalApisShouldBypassResourcePermission() {
    assertTrue(permissionService.isPersonalApi(Constants.USER_MENU_URL));
    assertTrue(permissionService.isPersonalApi(Constants.USER_QUERY_URL));
    assertTrue(permissionService.isPersonalApi(Constants.USER_RESOURCES_URL));
    assertTrue(permissionService.isPersonalApi(Constants.GROUP_USER_TREE_URL));
    assertFalse(permissionService.isPersonalApi("/v1/devops/resources"),
        "资源管理接口不能被当成个人接口放行");
    assertFalse(permissionService.isPersonalApi("/v1/devops/users"),
        "用户管理接口不能被当成个人接口放行");
    assertFalse(permissionService.isPersonalApi("/v1/devops/user/list"));
  }

  @Test
  void matchPermissionShouldAcceptSyncedWildcardOperateResource() {
    ResourceBO resource = new ResourceBO();
    resource.setResourceId("p1");
    resource.setContent("pipeline:execute");
    resource.setOperate(Constants.ANY_OPERATE);

    assertTrue(permissionService.matchPermission(Collections.singletonList(resource),
        PermissionPoint.PIPELINE_EXECUTE));
    assertFalse(permissionService.matchPermission(Collections.singletonList(resource),
        PermissionPoint.PIPELINE_READ));
  }

  @Test
  void matchPermissionShouldRejectNonWildcardOperateAndBlankCode() {
    ResourceBO resource = new ResourceBO();
    resource.setContent("pipeline:execute");
    resource.setOperate("GET");
    ResourceBO blankCode = new ResourceBO();
    blankCode.setContent("");
    blankCode.setOperate(Constants.ANY_OPERATE);

    assertFalse(permissionService.matchPermission(Collections.singletonList(resource),
        PermissionPoint.PIPELINE_EXECUTE));
    assertFalse(permissionService.matchPermission(Arrays.asList(resource, blankCode),
        PermissionPoint.PIPELINE_EXECUTE));
    assertFalse(permissionService.matchPermission(Collections.singletonList(resource), null));
  }
}
