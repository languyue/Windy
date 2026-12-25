package com.zj.demand.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.support.exception.ApiException;
import com.zj.demand.entity.IterationDto;
import com.zj.demand.entity.IterationMemberDto;
import com.zj.demand.entity.IterationStatisticDto;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.IterationBO;
import com.zj.domain.entity.bo.service.ResourceMemberBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.IterationStatus;
import com.zj.domain.entity.enums.MemberType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.IBugQueryRepository;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.repository.demand.ICommentCommandRepository;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.domain.repository.demand.IMemberCommandRepository;
import com.zj.domain.repository.demand.IterationCommandRepository;
import com.zj.domain.service.demand.BusinessStatusDomainService;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 迭代应用服务测试：锁定迭代成员可见性、自动开始幂等条件、删除前置校验与清理动作、
 * 完成迭代前的工作项终态校验等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class IterationServiceTest {

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private IBugQueryRepository bugRepository;

  @Mock
  private IterationCommandRepository iterationRepository;

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IAuthService authService;

  @Mock
  private IMemberCommandRepository memberRepository;

  @Mock
  private IBusinessStatusQueryRepository businessStatusRepository;

  @Mock
  private ICommentCommandRepository commentRepository;

  @Mock
  private BusinessStatusDomainService businessStatusDomainService;

  @Mock
  private StatusTransitionDomainService statusTransitionDomainService;

  @Mock
  private SpaceAccessService spaceAccessService;

  private IterationService service;

  @BeforeEach
  void setUp() {
    service = new IterationService(demandRepository, bugRepository, iterationRepository, uniqueIdService,
        authService, memberRepository, businessStatusRepository, commentRepository,
        businessStatusDomainService, statusTransitionDomainService, spaceAccessService);
  }

  @Test
  void getSpaceIterationListShouldReturnEmptyWhenUserHasNoIterationMember() {
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(memberRepository.getByRelationMember("u1", MemberType.ITERATION_MEMBER.getType()))
        .thenReturn(Collections.emptyList());

    assertTrue(service.getSpaceIterationList("s1").isEmpty());
    verify(spaceAccessService).assertMember("s1");
    verify(iterationRepository, never()).getIterationList(anyString(), anyList());
  }

  @Test
  void getSpaceIterationListShouldQueryByMemberIterationIds() {
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(memberRepository.getByRelationMember("u1", MemberType.ITERATION_MEMBER.getType()))
        .thenReturn(Arrays.asList(member("it1"), member("it2")));
    when(iterationRepository.getIterationList("s1", Arrays.asList("it1", "it2")))
        .thenReturn(Arrays.asList(iteration("it1", 1, "s1", "u1"), iteration("it2", 2, "s1", "u1")));

    List<IterationBO> iterations = service.getSpaceIterationList("s1");

    assertEquals(2, iterations.size());
    assertEquals("it1", iterations.get(0).getIterationId());
  }

  @Test
  void autoStartIterationShouldIgnoreBlankIterationId() {
    service.autoStartIteration(BusinessStatusType.DEMAND, 3, " ");

    verifyNoInteractions(statusTransitionDomainService, iterationRepository);
  }

  @Test
  void autoStartIterationShouldIgnoreNotStartedWorkItem() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.DEMAND, 1)).thenReturn(false);

    service.autoStartIteration(BusinessStatusType.DEMAND, 1, "it1");

    verifyNoInteractions(iterationRepository);
  }

  @Test
  void autoStartIterationShouldIgnoreMissingIteration() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.DEMAND, 3)).thenReturn(true);
    when(iterationRepository.getIteration("it1")).thenReturn(null);

    service.autoStartIteration(BusinessStatusType.DEMAND, 3, "it1");

    verify(statusTransitionDomainService, never()).assertCanTransit(any(), any(), any(), any());
    verify(iterationRepository, never()).updateIterationStatusIfMatch(anyString(), any(), any());
  }

  @Test
  void autoStartIterationShouldIgnoreIterationAlreadyStarted() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.DEMAND, 3)).thenReturn(true);
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.WORKING.getType(), "s1", "u1"));

    service.autoStartIteration(BusinessStatusType.DEMAND, 3, "it1");

    verify(statusTransitionDomainService, never()).assertCanTransit(any(), any(), any(), any());
    verify(iterationRepository, never()).updateIterationStatusIfMatch(anyString(), any(), any());
  }

  @Test
  void autoStartIterationShouldTransitNotHandleIterationToWorking() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.DEMAND, 3)).thenReturn(true);
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.NOT_HANDLE.getType(), "s1", "u1"));
    when(iterationRepository.updateIterationStatusIfMatch("it1", IterationStatus.NOT_HANDLE.getType(),
        IterationStatus.WORKING.getType())).thenReturn(true);

    service.autoStartIteration(BusinessStatusType.DEMAND, 3, "it1");

    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.ITERATION,
        IterationStatus.NOT_HANDLE.getType(), IterationStatus.WORKING.getType(), StatusAction.AUTO_START);
    verify(iterationRepository).updateIterationStatusIfMatch("it1", IterationStatus.NOT_HANDLE.getType(),
        IterationStatus.WORKING.getType());
  }

  @Test
  void autoStartIterationsShouldIgnoreEmptyCollection() {
    service.autoStartIterations(BusinessStatusType.DEMAND, 3, Collections.emptyList());
    service.autoStartIterations(BusinessStatusType.DEMAND, 3, null);

    verifyNoInteractions(statusTransitionDomainService, iterationRepository);
  }

  @Test
  void autoStartIterationsShouldIgnoreNotStartedStatus() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.BUG, 1)).thenReturn(false);

    service.autoStartIterations(BusinessStatusType.BUG, 1, Collections.singletonList("it1"));

    verifyNoInteractions(iterationRepository);
  }

  @Test
  void autoStartIterationsShouldFilterBlankAndDeduplicateIterationIds() {
    when(statusTransitionDomainService.isWorkItemStarted(BusinessStatusType.DEMAND, 3)).thenReturn(true);
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.WORKING.getType(), "s1", "u1"));

    service.autoStartIterations(BusinessStatusType.DEMAND, 3, Arrays.asList("it1", " ", null, "it1"));

    verify(iterationRepository, times(1)).getIteration("it1");
    verify(iterationRepository, never()).updateIterationStatusIfMatch(anyString(), any(), any());
  }

  @Test
  void deleteIterationShouldThrowWhenIterationNotExist() {
    when(iterationRepository.getIteration("it1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteIteration("it1"));

    assertEquals("Iteration.000001", exception.getCode());
    verifyNoInteractions(spaceAccessService, bugRepository, demandRepository);
  }

  @Test
  void deleteIterationShouldThrowWhenIterationHasUnfinishedBugs() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(bugRepository.getIterationNotHandleBugs("it1"))
        .thenReturn(Collections.singletonList(bug("b1", 2, 1)));

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteIteration("it1"));

    assertEquals("Iteration.00003", exception.getCode());
    verify(iterationRepository, never()).deleteIteration(anyString());
    verifyNoInteractions(commentRepository);
  }

  @Test
  void deleteIterationShouldThrowWhenIterationHasUnfinishedDemands() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(bugRepository.getIterationNotHandleBugs("it1")).thenReturn(Collections.emptyList());
    when(demandRepository.getIterationNotHandleDemands("it1"))
        .thenReturn(Collections.singletonList(demand("d1", 3, 1)));

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteIteration("it1"));

    assertEquals("Iteration.000002", exception.getCode());
    verify(iterationRepository, never()).deleteIteration(anyString());
    verifyNoInteractions(memberRepository, commentRepository);
  }

  @Test
  void deleteIterationShouldSkipCleanupWhenRepositoryDeleteFails() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(bugRepository.getIterationNotHandleBugs("it1")).thenReturn(Collections.emptyList());
    when(demandRepository.getIterationNotHandleDemands("it1")).thenReturn(Collections.emptyList());
    when(iterationRepository.deleteIteration("it1")).thenReturn(false);

    assertFalse(service.deleteIteration("it1"));

    verify(memberRepository, never()).deleteResourceMemberByType(anyString(), any());
    verifyNoInteractions(commentRepository);
  }

  @Test
  void deleteIterationShouldCleanMembersAndCommentsAfterDelete() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(bugRepository.getIterationNotHandleBugs("it1")).thenReturn(Collections.emptyList());
    when(demandRepository.getIterationNotHandleDemands("it1")).thenReturn(Collections.emptyList());
    when(iterationRepository.deleteIteration("it1")).thenReturn(true);
    when(memberRepository.deleteResourceMemberByType("it1", MemberType.ITERATION_MEMBER)).thenReturn(true);
    when(commentRepository.deleteByRelativeId("it1")).thenReturn(true);

    assertTrue(service.deleteIteration("it1"));

    verify(spaceAccessService).assertMember("s1");
    verify(memberRepository).deleteResourceMemberByType("it1", MemberType.ITERATION_MEMBER);
    verify(commentRepository).deleteByRelativeId("it1");
  }

  @Test
  void getIterationShouldAssertMemberAndReturnIteration() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));

    IterationBO iteration = service.getIteration("it1");

    assertEquals("it1", iteration.getIterationId());
    verify(spaceAccessService).assertMember("s1");
  }

  @Test
  void getIterationShouldThrowWhenIterationNotExist() {
    when(iterationRepository.getIteration("it1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.getIteration("it1"));

    assertEquals("Iteration.000001", exception.getCode());
    verifyNoInteractions(spaceAccessService);
  }

  @Test
  void getIterationStatisticShouldCountItemsAndSumWorkloadIgnoringNulls() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(demandRepository.getIterationDemand("it1"))
        .thenReturn(Arrays.asList(demand("d1", 3, 3), demand("d2", 3, null), demand("d3", 2, 2)));
    when(bugRepository.getIterationBugs("it1"))
        .thenReturn(Arrays.asList(bug("b1", 2, 4), bug("b2", 2, null)));

    IterationStatisticDto statistic = service.getIterationStatistic("it1");

    assertEquals(3, statistic.getDemandCount());
    assertEquals(2, statistic.getBugCount());
    assertEquals(0, statistic.getWorkCount());
    assertEquals(9, statistic.getWorkload());
  }

  @Test
  void queryIterationMembersShouldDelegateToMemberRepository() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(memberRepository.getResourceUserMembers("it1", MemberType.ITERATION_MEMBER.getType()))
        .thenReturn(Collections.singletonList(new UserBO()));

    assertEquals(1, service.queryIterationMembers("it1").size());
    verify(spaceAccessService).assertMember("s1");
  }

  @Test
  void addIterationMemberShouldRejectUserNotInSpace() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(spaceAccessService.isMember("s1", "u2")).thenReturn(false);
    IterationMemberDto memberDto = new IterationMemberDto();
    memberDto.setIterationId("it1");
    memberDto.setUserId("u2");

    ApiException exception = assertThrows(ApiException.class,
        () -> service.addIterationMember(memberDto));

    assertEquals("Iteration.000006", exception.getCode());
    verify(memberRepository, never()).addResourceMember(any());
  }

  @Test
  void addIterationMemberShouldAddMemberWhenUserIsSpaceMember() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(spaceAccessService.isMember("s1", "u2")).thenReturn(true);
    when(memberRepository.addResourceMember(any())).thenReturn(true);
    IterationMemberDto memberDto = new IterationMemberDto();
    memberDto.setIterationId("it1");
    memberDto.setUserId("u2");

    assertTrue(service.addIterationMember(memberDto));

    ArgumentCaptor<ResourceMemberBO> captor = ArgumentCaptor.forClass(ResourceMemberBO.class);
    verify(memberRepository).addResourceMember(captor.capture());
    assertEquals("it1", captor.getValue().getResourceId());
    assertEquals("u2", captor.getValue().getRelationId());
    assertEquals(MemberType.ITERATION_MEMBER.getType(), captor.getValue().getMemberType());
  }

  @Test
  void deleteIterationMemberShouldRejectCreator() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "creator"));

    ApiException exception = assertThrows(ApiException.class,
        () -> service.deleteIterationMember("it1", "creator"));

    assertEquals("Iteration.000007", exception.getCode());
    verify(memberRepository, never()).deleteResourceMember(anyString(), anyString(), any());
  }

  @Test
  void deleteIterationMemberShouldDeleteOtherMember() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "creator"));
    when(memberRepository.deleteResourceMember("it1", "u2", MemberType.ITERATION_MEMBER)).thenReturn(true);

    assertTrue(service.deleteIterationMember("it1", "u2"));
  }

  @Test
  void getIterationStatusesShouldReturnRepositoryStatuses() {
    List<BusinessStatusBO> statuses = Collections.singletonList(new BusinessStatusBO());
    when(businessStatusRepository.getIterationStatuses()).thenReturn(statuses);

    assertEquals(statuses, service.getIterationStatuses());
  }

  @Test
  void checkIterationUnchangeableShouldIgnoreBlankIterationId() {
    service.checkIterationUnchangeable(" ");

    verifyNoInteractions(iterationRepository, businessStatusDomainService);
  }

  @Test
  void checkIterationUnchangeableShouldIgnoreMissingIteration() {
    when(iterationRepository.getIteration("it1")).thenReturn(null);

    service.checkIterationUnchangeable("it1");

    verify(businessStatusDomainService, never()).isUnchangeable(any(BusinessStatusType.class), any());
  }

  @Test
  void checkIterationUnchangeableShouldThrowWhenIterationIsTerminal() {
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.COMPLETE.getType(), "s1", "u1"));
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.ITERATION,
        IterationStatus.COMPLETE.getType())).thenReturn(true);

    ApiException exception = assertThrows(ApiException.class,
        () -> service.checkIterationUnchangeable("it1"));

    assertEquals("Iteration.000004", exception.getCode());
  }

  @Test
  void checkIterationUnchangeableShouldPassWhenIterationIsEditable() {
    when(iterationRepository.getIteration("it1")).thenReturn(iteration("it1", 2, "s1", "u1"));
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.ITERATION, 2)).thenReturn(false);

    service.checkIterationUnchangeable("it1");

    verify(businessStatusDomainService).isUnchangeable(BusinessStatusType.ITERATION, 2);
  }

  @Test
  void createIterationShouldRejectBlankSpaceId() {
    IterationDto dto = new IterationDto();
    dto.setSpaceId(" ");

    ApiException exception = assertThrows(ApiException.class, () -> service.createIteration(dto));

    assertEquals("Common.000002", exception.getCode());
    verifyNoInteractions(spaceAccessService, uniqueIdService, iterationRepository, memberRepository);
  }

  @Test
  void createIterationShouldGenerateIdAndAddCreatorAsMember() {
    IterationDto dto = new IterationDto();
    dto.setSpaceId("s1");
    dto.setName("sprint-1");
    when(uniqueIdService.getUniqueId()).thenReturn("it-new");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(iterationRepository.createIteration(any())).thenAnswer(invocation -> invocation.getArgument(0));
    when(memberRepository.addResourceMember(any())).thenReturn(true);

    IterationBO created = service.createIteration(dto);

    assertEquals("it-new", created.getIterationId());
    assertEquals("u1", created.getUserId());
    assertEquals("sprint-1", created.getName());
    assertEquals("s1", created.getSpaceId());
    verify(spaceAccessService).assertMember("s1");
    ArgumentCaptor<ResourceMemberBO> captor = ArgumentCaptor.forClass(ResourceMemberBO.class);
    verify(memberRepository).addResourceMember(captor.capture());
    assertEquals("it-new", captor.getValue().getResourceId());
    assertEquals("u1", captor.getValue().getRelationId());
    assertEquals(MemberType.ITERATION_MEMBER.getType(), captor.getValue().getMemberType());
  }

  @Test
  void createIterationShouldSkipMemberWhenCreateReturnsNull() {
    IterationDto dto = new IterationDto();
    dto.setSpaceId("s1");
    dto.setName("sprint-1");
    when(uniqueIdService.getUniqueId()).thenReturn("it-new");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(iterationRepository.createIteration(any())).thenReturn(null);

    assertNull(service.createIteration(dto));

    verify(memberRepository, never()).addResourceMember(any());
  }

  @Test
  void updateIterationShouldThrowWhenIterationNotExist() {
    IterationDto dto = new IterationDto();
    dto.setName("new-name");
    when(iterationRepository.getIteration("it1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class,
        () -> service.updateIteration("it1", dto));

    assertEquals("Iteration.000001", exception.getCode());
    verifyNoInteractions(spaceAccessService, businessStatusDomainService, statusTransitionDomainService);
  }

  @Test
  void updateIterationShouldAssertMemberForCurrentAndChangedSpace() {
    IterationDto dto = new IterationDto();
    dto.setSpaceId("s2");
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.WORKING.getType(), "s1", "u1"));
    when(iterationRepository.updateIteration(any())).thenReturn(true);

    assertTrue(service.updateIteration("it1", dto));

    verify(spaceAccessService).assertMember("s1");
    verify(spaceAccessService).assertMember("s2");
    verify(businessStatusDomainService).checkEditable(BusinessStatusType.ITERATION,
        IterationStatus.WORKING.getType());
    verify(statusTransitionDomainService, never()).assertCanTransit(any(), any(), any(), any());
  }

  @Test
  void updateIterationShouldRejectCompletingWithUnfinishedWorkItems() {
    IterationDto dto = new IterationDto();
    dto.setStatus(IterationStatus.COMPLETE.getType());
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.WORKING.getType(), "s1", "u1"));
    when(demandRepository.getIterationDemand("it1"))
        .thenReturn(Collections.singletonList(demand("d1", 3, 1)));
    when(bugRepository.getIterationBugs("it1"))
        .thenReturn(Collections.singletonList(bug("b1", 2, 1)));
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.DEMAND, 3)).thenReturn(false);
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.BUG, 2)).thenReturn(false);

    ApiException exception = assertThrows(ApiException.class,
        () -> service.updateIteration("it1", dto));

    assertEquals("Iteration.000008", exception.getCode());
    assertTrue(exception.getMessage().contains("1 个需求、1 个缺陷"));
    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.ITERATION,
        IterationStatus.WORKING.getType(), IterationStatus.COMPLETE.getType(), StatusAction.USER_UPDATE);
    verify(iterationRepository, never()).updateIteration(any());
  }

  @Test
  void updateIterationShouldAllowCompletingWhenAllWorkItemsTerminal() {
    IterationDto dto = new IterationDto();
    dto.setStatus(IterationStatus.COMPLETE.getType());
    when(iterationRepository.getIteration("it1"))
        .thenReturn(iteration("it1", IterationStatus.WORKING.getType(), "s1", "u1"));
    when(demandRepository.getIterationDemand("it1"))
        .thenReturn(Collections.singletonList(demand("d1", 8, 1)));
    when(bugRepository.getIterationBugs("it1"))
        .thenReturn(Collections.singletonList(bug("b1", 6, 1)));
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.DEMAND, 8)).thenReturn(true);
    when(businessStatusDomainService.isUnchangeable(BusinessStatusType.BUG, 6)).thenReturn(true);
    when(iterationRepository.updateIteration(any())).thenReturn(true);

    assertTrue(service.updateIteration("it1", dto));

    ArgumentCaptor<IterationBO> captor = ArgumentCaptor.forClass(IterationBO.class);
    verify(iterationRepository).updateIteration(captor.capture());
    assertEquals(IterationStatus.COMPLETE.getType(), captor.getValue().getStatus());
  }

  private IterationBO iteration(String iterationId, Integer status, String spaceId, String userId) {
    IterationBO iteration = new IterationBO();
    iteration.setIterationId(iterationId);
    iteration.setStatus(status);
    iteration.setSpaceId(spaceId);
    iteration.setUserId(userId);
    return iteration;
  }

  private ResourceMemberBO member(String resourceId) {
    ResourceMemberBO member = new ResourceMemberBO();
    member.setResourceId(resourceId);
    member.setRelationId("u1");
    member.setMemberType(MemberType.ITERATION_MEMBER.getType());
    return member;
  }

  private DemandBO demand(String demandId, Integer status, Integer workload) {
    DemandBO demand = new DemandBO();
    demand.setDemandId(demandId);
    demand.setStatus(status);
    demand.setWorkload(workload);
    return demand;
  }

  private BugBO bug(String bugId, Integer status, Integer workload) {
    BugBO bug = new BugBO();
    bug.setBugId(bugId);
    bug.setStatus(status);
    bug.setWorkload(workload);
    return bug;
  }
}
