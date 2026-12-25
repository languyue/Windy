package com.zj.demand.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.demand.SpaceBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.demand.ISpaceQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 空间访问控制测试：锁定空间管理员恒为创建者、成员由成员记录维护、可访问空间去重保序等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class SpaceAccessServiceTest {

  @Mock
  private ISpaceQueryRepository spaceRepository;

  @Mock
  private IMemberCommandRepository memberRepository;

  @Mock
  private IAuthService authService;

  private SpaceAccessService service;

  @BeforeEach
  void setUp() {
    service = new SpaceAccessService(spaceRepository, memberRepository, authService);
  }

  @Test
  void getAccessibleSpaceIdsShouldReturnEmptyForBlankUserId() {
    assertTrue(service.getAccessibleSpaceIds(null).isEmpty());
    assertTrue(service.getAccessibleSpaceIds(" ").isEmpty());
    verifyNoInteractions(memberRepository, spaceRepository);
  }

  @Test
  void getAccessibleSpaceIdsShouldMergeMemberAndOwnedSpacesWithoutDuplicates() {
    when(memberRepository.getByRelationMember("u1", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Arrays.asList(member("s1"), member("s2"), member(" ")));
    when(spaceRepository.getSpacesByUserId("u1"))
        .thenReturn(Arrays.asList(space("s2", "u1"), space("", "u1"), space("s3", "u1")));

    List<String> spaceIds = service.getAccessibleSpaceIds("u1");

    assertEquals(Arrays.asList("s1", "s2", "s3"), spaceIds);
  }

  @Test
  void getAccessibleSpaceIdsShouldIncludeOwnedSpacesWhenNoMemberRecords() {
    when(memberRepository.getByRelationMember("u1", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Collections.emptyList());
    when(spaceRepository.getSpacesByUserId("u1"))
        .thenReturn(Collections.singletonList(space("s1", "u1")));

    assertEquals(Collections.singletonList("s1"), service.getAccessibleSpaceIds("u1"));
  }

  @Test
  void isMemberShouldReturnFalseForBlankParamsWithoutQuery() {
    assertFalse(service.isMember(null, "u1"));
    assertFalse(service.isMember("s1", " "));
    verifyNoInteractions(spaceRepository, memberRepository);
  }

  @Test
  void isMemberShouldReturnFalseWhenSpaceNotExist() {
    when(spaceRepository.getSpace("s1")).thenReturn(null);

    assertFalse(service.isMember("s1", "u1"));
    verify(memberRepository, never()).getByRelationMember(anyString(), anyString());
  }

  @Test
  void isMemberShouldReturnTrueForSpaceOwner() {
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "u1"));

    assertTrue(service.isMember("s1", "u1"));
    verify(memberRepository, never()).getByRelationMember(anyString(), anyString());
  }

  @Test
  void isMemberShouldCheckMemberRecordsForNonOwner() {
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));
    when(memberRepository.getByRelationMember("u2", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Arrays.asList(member("other"), member("s1")));

    assertTrue(service.isMember("s1", "u2"));
  }

  @Test
  void isMemberShouldReturnFalseWhenNoMemberRecordMatchesSpace() {
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));
    when(memberRepository.getByRelationMember("u2", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Collections.singletonList(member("other")));

    assertFalse(service.isMember("s1", "u2"));
  }

  @Test
  void isAdminShouldOnlyTreatOwnerAsAdmin() {
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));

    assertTrue(service.isAdmin("s1", "owner"));
    assertFalse(service.isAdmin("s1", "u2"));
    assertFalse(service.isAdmin(" ", "owner"));
    assertFalse(service.isAdmin("s1", " "));
  }

  @Test
  void isAdminBySpaceShouldGuardNullSpaceAndBlankUser() {
    SpaceBO space = space("s1", "owner");

    assertFalse(service.isAdmin((SpaceBO) null, "owner"));
    assertFalse(service.isAdmin(space, (String) null));
    assertTrue(service.isAdmin(space, "owner"));
    assertFalse(service.isAdmin(space, "u2"));
  }

  @Test
  void assertMemberShouldPassForCurrentMember() {
    when(authService.getCurrentUserId()).thenReturn("owner");
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));

    service.assertMember("s1");
  }

  @Test
  void assertMemberShouldThrowPermissionErrorWhenNotMember() {
    when(authService.getCurrentUserId()).thenReturn("u2");
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));
    when(memberRepository.getByRelationMember("u2", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Collections.emptyList());

    ApiException exception = assertThrows(ApiException.class, () -> service.assertMember("s1"));
    assertEquals("Auth.000005", exception.getCode());
  }

  @Test
  void assertAcceptorMemberShouldAllowBlankAcceptor() {
    service.assertAcceptorMember("s1", " ");
    service.assertAcceptorMember("s1", null);
    verifyNoInteractions(spaceRepository, memberRepository);
  }

  @Test
  void assertAcceptorMemberShouldRejectNonMemberAcceptor() {
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));
    when(memberRepository.getByRelationMember("u2", MemberType.SPACE_MEMBER.getType()))
        .thenReturn(Collections.emptyList());

    ApiException exception = assertThrows(ApiException.class,
        () -> service.assertAcceptorMember("s1", "u2"));
    assertEquals("Space.000007", exception.getCode());
  }

  @Test
  void assertAdminShouldThrowWhenCurrentUserIsNotOwner() {
    when(authService.getCurrentUserId()).thenReturn("u2");
    when(spaceRepository.getSpace("s1")).thenReturn(space("s1", "owner"));

    ApiException exception = assertThrows(ApiException.class, () -> service.assertAdmin("s1"));
    assertEquals("Auth.000005", exception.getCode());
  }

  private SpaceBO space(String spaceId, String userId) {
    SpaceBO space = new SpaceBO();
    space.setSpaceId(spaceId);
    space.setUserId(userId);
    return space;
  }

  private ResourceMemberBO member(String resourceId) {
    ResourceMemberBO member = new ResourceMemberBO();
    member.setResourceId(resourceId);
    member.setMemberType(MemberType.SPACE_MEMBER.getType());
    return member;
  }
}
