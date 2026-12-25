package com.zj.service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.auth.ResourceBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IResourceQueryRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 环境管理访问控制辅助回归：登录用户校验、管理员判定与用户名称批量解析。
 *
 * @author guyuelan
 */
public class EnvironmentAccessHelperTest {

  private IAuthService authService;
  private IUserQueryRepository userRepository;
  private IResourceQueryRepository resourceRepository;
  private EnvironmentAccessHelper helper;

  @BeforeEach
  void setUp() {
    authService = mock(IAuthService.class);
    userRepository = mock(IUserQueryRepository.class);
    resourceRepository = mock(IResourceQueryRepository.class);
    helper = new EnvironmentAccessHelper(authService, userRepository, resourceRepository);
  }

  @Test
  void requireCurrentUserIdShouldReturnUserIdOrThrowTokenInvalid() {
    when(authService.getCurrentUserId()).thenReturn("user-1");
    assertEquals("user-1", helper.requireCurrentUserId());

    when(authService.getCurrentUserId()).thenReturn("  ");
    ApiException exception = assertThrows(ApiException.class, () -> helper.requireCurrentUserId());
    assertEquals("Auth.000001", exception.getCode());
    assertEquals("token无效", exception.getMessage());
    assertEquals(401, exception.getHttpStatus());

    when(authService.getCurrentUserId()).thenReturn(null);
    assertThrows(ApiException.class, () -> helper.requireCurrentUserId());
  }

  @Test
  void isAdminShouldReturnFalseForBlankUserWithoutQuery() {
    assertFalse(helper.isAdmin(null));
    assertFalse(helper.isAdmin("  "));
    verifyNoInteractions(resourceRepository, userRepository);
  }

  @Test
  void isAdminShouldReturnTrueWhenUserResourceMatchesSystemWrite() {
    when(resourceRepository.getResourceByUserId("user-1"))
        .thenReturn(Collections.singletonList(resource("system:write", "*")));
    when(userRepository.getUserByUserId("user-1")).thenReturn(user("user-1", null));

    assertTrue(helper.isAdmin("user-1"));
  }

  @Test
  void isAdminShouldReturnTrueWhenGroupResourceMatchesSystemWrite() {
    when(resourceRepository.getResourceByUserId("user-1")).thenReturn(null);
    when(userRepository.getUserByUserId("user-1")).thenReturn(user("user-1", "group-1"));
    when(resourceRepository.getResourceByUserId("group-1"))
        .thenReturn(Collections.singletonList(resource("system:write", "*")));

    assertTrue(helper.isAdmin("user-1"));
  }

  @Test
  void isAdminShouldReturnFalseWhenNoResourceMatches() {
    when(resourceRepository.getResourceByUserId("user-1")).thenReturn(Arrays.asList(
        null, resource("system:read", "*"), resource("system:write", "view")));
    when(userRepository.getUserByUserId("user-1")).thenReturn(user("user-1", " "));

    assertFalse(helper.isAdmin("user-1"));
    verify(resourceRepository, never()).getResourceByUserId(" ");

    when(userRepository.getUserByUserId("user-2")).thenReturn(null);
    when(resourceRepository.getResourceByUserId("user-2")).thenReturn(null);
    assertFalse(helper.isAdmin("user-2"));
  }

  @Test
  void getUserMapShouldReturnEmptyForNullOrEmptyOrBlankIds() {
    assertTrue(helper.getUserMap(null).isEmpty());
    assertTrue(helper.getUserMap(Collections.emptyList()).isEmpty());
    assertTrue(helper.getUserMap(Arrays.asList(null, "  ")).isEmpty());
    verifyNoInteractions(userRepository);
  }

  @Test
  @SuppressWarnings("unchecked")
  void getUserMapShouldDistinctFilterAndKeepFirstUser() {
    UserBO first = user("u1", null);
    first.setNickName("First");
    UserBO duplicate = user("u1", null);
    duplicate.setNickName("Duplicate");
    UserBO second = user("u2", null);
    when(userRepository.getUserByUserList(anyList()))
        .thenReturn(Arrays.asList(null, user("  ", null), first, duplicate, second));

    Map<String, UserBO> userMap = helper.getUserMap(Arrays.asList("u1", " ", "u2", "u1"));

    assertEquals(2, userMap.size());
    assertSame(first, userMap.get("u1"));
    assertSame(second, userMap.get("u2"));
    ArgumentCaptor<List<String>> captor = ArgumentCaptor.forClass(List.class);
    verify(userRepository).getUserByUserList(captor.capture());
    assertEquals(Arrays.asList("u1", "u2"), captor.getValue());
  }

  @Test
  void getUserMapShouldReturnEmptyWhenRepositoryReturnsNull() {
    when(userRepository.getUserByUserList(Collections.singletonList("u1"))).thenReturn(null);
    assertTrue(helper.getUserMap(Collections.singletonList("u1")).isEmpty());
  }

  @Test
  void displayNameShouldResolveByPriority() {
    UserBO nick = user("u1", null);
    nick.setNickName("小张");
    nick.setUserName("zhangsan");
    UserBO nameOnly = user("u2", null);
    nameOnly.setUserName("lisi");
    UserBO empty = user("u3", null);
    Map<String, UserBO> userMap = new LinkedHashMap<>();
    userMap.put("u1", nick);
    userMap.put("u2", nameOnly);
    userMap.put("u3", empty);

    assertNull(helper.displayName(userMap, " "));
    assertNull(helper.displayName(userMap, null));
    assertEquals("u-missing", helper.displayName(userMap, "u-missing"));
    assertEquals("小张", helper.displayName(userMap, "u1"));
    assertEquals("lisi", helper.displayName(userMap, "u2"));
    assertEquals("u3", helper.displayName(userMap, "u3"));
  }

  @Test
  void userDisplayNameShouldLoadUserAndFallbackToUserId() {
    assertNull(helper.userDisplayName(null));
    assertNull(helper.userDisplayName("  "));
    verifyNoInteractions(userRepository, authService, resourceRepository);

    UserBO user = user("u1", null);
    user.setNickName("小明");
    when(userRepository.getUserByUserList(Collections.singletonList("u1")))
        .thenReturn(Collections.singletonList(user));
    assertEquals("小明", helper.userDisplayName("u1"));

    when(userRepository.getUserByUserList(Collections.singletonList("u2"))).thenReturn(null);
    assertEquals("u2", helper.userDisplayName("u2"));
  }

  private ResourceBO resource(String content, String operate) {
    ResourceBO resource = new ResourceBO();
    resource.setContent(content);
    resource.setOperate(operate);
    return resource;
  }

  private UserBO user(String userId, String groupId) {
    UserBO user = new UserBO();
    user.setUserId(userId);
    user.setGroupId(groupId);
    return user;
  }
}
