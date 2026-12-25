package com.zj.demand.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.event.CodeChangePublishedEvent;
import com.zj.contract.event.CodePushedEvent;
import com.zj.contract.interaction.codechange.CodeChangeView;
import com.zj.contract.interaction.codechange.ICodeChangeReader;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.WorkTaskBO;
import com.zj.domain.entity.enums.BugStatus;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.DemandStatus;
import com.zj.domain.entity.enums.RelationType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.entity.enums.WorkTaskStatus;
import com.zj.domain.repository.demand.IBugCommandRepository;
import com.zj.domain.repository.demand.IDemandCommandRepository;
import com.zj.domain.repository.demand.IWorkTaskCommandRepository;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 发布事件应用服务测试：锁定代码推送推进"研发中"、代码发布按分支全发布判定"已发布/研发中"、
 * 工作项发布即完成，以及迭代自动开始仅传递已完成流转的资源迭代等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class PublishEndServiceTest {

  @Mock
  private ICodeChangeReader codeChangeReader;

  @Mock
  private IDemandCommandRepository demandRepository;

  @Mock
  private IBugCommandRepository bugRepository;

  @Mock
  private IWorkTaskCommandRepository workTaskRepository;

  @Mock
  private StatusTransitionDomainService statusTransitionDomainService;

  @Mock
  private IterationService iterationService;

  private PublishEndService service;

  @BeforeEach
  void setUp() {
    service = new PublishEndService(codeChangeReader, demandRepository, bugRepository, workTaskRepository,
        statusTransitionDomainService, iterationService);
  }

  @Test
  void onCodePushedShouldIgnoreNullOrEmptyRelationMap() {
    CodePushedEvent nullMapEvent = new CodePushedEvent();
    nullMapEvent.setServiceId("svc");
    service.onCodePushed(nullMapEvent);

    CodePushedEvent emptyMapEvent = new CodePushedEvent();
    emptyMapEvent.setServiceId("svc");
    emptyMapEvent.setRelationMap(Collections.emptyMap());
    service.onCodePushed(emptyMapEvent);

    verifyNoInteractions(demandRepository, bugRepository, workTaskRepository, codeChangeReader,
        statusTransitionDomainService, iterationService);
  }

  @Test
  void onCodePushedShouldMarkDemandsProcessingAndAutoStartFilteredIterations() {
    CodePushedEvent event = pushedEvent(RelationType.DEMAND, Arrays.asList("d1", "d2"));
    when(demandRepository.getDemandsByIds(Arrays.asList("d1", "d2")))
        .thenReturn(Arrays.asList(demand("d1", DemandStatus.NOT_HANDLE.getType(), "it1"),
            demand("d2", DemandStatus.ACCEPTED.getType(), "it2")));
    when(demandRepository.batchUpdateProcessing(Arrays.asList("d1", "d2"))).thenReturn(true);

    service.onCodePushed(event);

    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.DEMAND,
        DemandStatus.NOT_HANDLE.getType(), DemandStatus.WORKING.getType(), StatusAction.SYSTEM_PUSH);
    verify(demandRepository).batchUpdateProcessing(Arrays.asList("d1", "d2"));
    verify(iterationService).autoStartIterations(BusinessStatusType.DEMAND,
        DemandStatus.WORKING.getType(), Collections.singletonList("it1"));
    verifyNoInteractions(bugRepository);
  }

  @Test
  void onCodePushedShouldSkipAutoStartWhenBatchUpdateFails() {
    CodePushedEvent event = pushedEvent(RelationType.DEMAND, Collections.singletonList("d1"));
    when(demandRepository.getDemandsByIds(Collections.singletonList("d1")))
        .thenReturn(Collections.singletonList(demand("d1", DemandStatus.NOT_HANDLE.getType(), "it1")));
    when(demandRepository.batchUpdateProcessing(Collections.singletonList("d1"))).thenReturn(false);

    service.onCodePushed(event);

    verify(iterationService, never()).autoStartIterations(any(), any(), anyList());
  }

  @Test
  void onCodePushedShouldMarkNotHandleBugsProcessing() {
    CodePushedEvent event = pushedEvent(RelationType.BUG, Collections.singletonList("b1"));
    when(bugRepository.getBugsByIds(Collections.singletonList("b1")))
        .thenReturn(Collections.singletonList(bug("b1", BugStatus.NOT_HANDLE.getType(), "it2")));
    when(bugRepository.batchUpdateProcessing(Collections.singletonList("b1"))).thenReturn(true);

    service.onCodePushed(event);

    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.BUG,
        BugStatus.NOT_HANDLE.getType(), BugStatus.WORKING.getType(), StatusAction.SYSTEM_PUSH);
    verify(iterationService).autoStartIterations(BusinessStatusType.BUG,
        BugStatus.WORKING.getType(), Collections.singletonList("it2"));
    verifyNoInteractions(demandRepository);
  }

  @Test
  void onCodePushedShouldIgnoreUnknownRelationTypes() {
    CodePushedEvent event = new CodePushedEvent();
    event.setServiceId("svc");
    Map<Integer, List<String>> relationMap = new HashMap<>();
    relationMap.put(99, Collections.singletonList("x1"));
    event.setRelationMap(relationMap);

    service.onCodePushed(event);

    verifyNoInteractions(demandRepository, bugRepository, statusTransitionDomainService, iterationService);
  }

  @Test
  void onCodeChangePublishedShouldIgnoreNullOrEmptyRelationMap() {
    CodeChangePublishedEvent nullMapEvent = new CodeChangePublishedEvent();
    nullMapEvent.setServiceId("svc");
    service.onCodeChangePublished(nullMapEvent);

    CodeChangePublishedEvent emptyMapEvent = new CodeChangePublishedEvent();
    emptyMapEvent.setServiceId("svc");
    emptyMapEvent.setRelationMap(Collections.emptyMap());
    service.onCodeChangePublished(emptyMapEvent);

    verifyNoInteractions(demandRepository, bugRepository, workTaskRepository, codeChangeReader,
        statusTransitionDomainService, iterationService);
  }

  @Test
  void onCodeChangePublishedShouldPublishDemandWhenAllBranchesPublished() {
    CodeChangePublishedEvent event = publishedEvent(RelationType.DEMAND, Collections.singletonList("d1"),
        Collections.singletonList("main"));
    when(codeChangeReader.listByRelation("d1", RelationType.DEMAND.getType()))
        .thenReturn(Collections.singletonList(change("main")));
    when(demandRepository.getNotCompleteDemandByIds(Collections.singletonList("d1")))
        .thenReturn(Collections.singletonList(demand("d1", DemandStatus.WORKING.getType(), "it1")));
    when(demandRepository.batchUpdateStatus(Collections.singletonList("d1"),
        DemandStatus.PUBLISHED.getType())).thenReturn(true);

    service.onCodeChangePublished(event);

    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.DEMAND,
        DemandStatus.WORKING.getType(), DemandStatus.PUBLISHED.getType(), StatusAction.SYSTEM_PUBLISH);
    verify(demandRepository).batchUpdateStatus(Collections.singletonList("d1"),
        DemandStatus.PUBLISHED.getType());
    verify(iterationService).autoStartIterations(BusinessStatusType.DEMAND,
        DemandStatus.PUBLISHED.getType(), Collections.singletonList("it1"));
    verify(demandRepository, never()).getDemandsByIds(anyList());
  }

  @Test
  void onCodeChangePublishedShouldPushDemandWhenSomeBranchNotPublished() {
    CodeChangePublishedEvent event = publishedEvent(RelationType.DEMAND, Collections.singletonList("d1"),
        Collections.singletonList("main"));
    when(codeChangeReader.listByRelation("d1", RelationType.DEMAND.getType()))
        .thenReturn(Arrays.asList(change("main"), change("feature")));
    when(demandRepository.getDemandsByIds(Collections.singletonList("d1")))
        .thenReturn(Collections.singletonList(demand("d1", DemandStatus.NOT_HANDLE.getType(), "it1")));
    when(demandRepository.batchUpdateProcessing(Collections.singletonList("d1"))).thenReturn(true);

    service.onCodeChangePublished(event);

    verify(demandRepository, never()).getNotCompleteDemandByIds(anyList());
    verify(demandRepository).batchUpdateProcessing(Collections.singletonList("d1"));
    verify(iterationService).autoStartIterations(BusinessStatusType.DEMAND,
        DemandStatus.WORKING.getType(), Collections.singletonList("it1"));
  }

  @Test
  void onCodeChangePublishedShouldTreatNoCodeChangeAsAllBranchesPublished() {
    CodeChangePublishedEvent event = publishedEvent(RelationType.DEMAND, Collections.singletonList("d1"),
        Collections.singletonList("main"));
    when(codeChangeReader.listByRelation("d1", RelationType.DEMAND.getType()))
        .thenReturn(Collections.emptyList());
    when(demandRepository.getNotCompleteDemandByIds(Collections.singletonList("d1")))
        .thenReturn(Collections.singletonList(demand("d1", DemandStatus.WAIT_TEST.getType(), "it1")));
    when(demandRepository.batchUpdateStatus(Collections.singletonList("d1"),
        DemandStatus.PUBLISHED.getType())).thenReturn(true);

    service.onCodeChangePublished(event);

    verify(demandRepository).batchUpdateStatus(Collections.singletonList("d1"),
        DemandStatus.PUBLISHED.getType());
    verify(demandRepository, never()).batchUpdateProcessing(anyList());
  }

  @Test
  void onCodeChangePublishedShouldPublishBugsAndCompleteWorkTasks() {
    Map<Integer, List<String>> relationMap = new HashMap<>();
    relationMap.put(RelationType.BUG.getType(), Collections.singletonList("b1"));
    relationMap.put(RelationType.WORK.getType(), Collections.singletonList("w1"));
    CodeChangePublishedEvent event = new CodeChangePublishedEvent();
    event.setServiceId("svc");
    event.setRelationMap(relationMap);
    event.setPublishBranches(Collections.singletonList("main"));
    when(codeChangeReader.listByRelation("b1", RelationType.BUG.getType()))
        .thenReturn(Collections.singletonList(change("main")));
    when(bugRepository.getNotCompleteBugs(Collections.singletonList("b1")))
        .thenReturn(Collections.singletonList(bug("b1", BugStatus.PASS.getType(), "it2")));
    when(bugRepository.batchUpdateStatus(Collections.singletonList("b1"), BugStatus.PUBLISHED.getType()))
        .thenReturn(true);
    when(workTaskRepository.getNotCompleteWorkTasks(Collections.singletonList("w1")))
        .thenReturn(Collections.singletonList(task("w1", WorkTaskStatus.WORKING.getType())));
    when(workTaskRepository.batchUpdateStatus(Collections.singletonList("w1"),
        WorkTaskStatus.COMPLETE.getType())).thenReturn(true);

    service.onCodeChangePublished(event);

    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.BUG,
        BugStatus.PASS.getType(), BugStatus.PUBLISHED.getType(), StatusAction.SYSTEM_PUBLISH);
    verify(iterationService).autoStartIterations(BusinessStatusType.BUG,
        BugStatus.PUBLISHED.getType(), Collections.singletonList("it2"));
    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.WORK,
        WorkTaskStatus.WORKING.getType(), WorkTaskStatus.COMPLETE.getType(), StatusAction.SYSTEM_PUBLISH);
    verify(workTaskRepository).batchUpdateStatus(Collections.singletonList("w1"),
        WorkTaskStatus.COMPLETE.getType());
    verify(iterationService, never()).autoStartIterations(eq(BusinessStatusType.WORK), any(), anyList());
    verifyNoInteractions(demandRepository);
  }

  @Test
  void onCodeChangePublishedShouldPushBugWhenBranchNotAllPublished() {
    CodeChangePublishedEvent event = publishedEvent(RelationType.BUG, Collections.singletonList("b1"),
        Collections.singletonList("main"));
    when(codeChangeReader.listByRelation("b1", RelationType.BUG.getType()))
        .thenReturn(Collections.singletonList(change("release")));
    when(bugRepository.getBugsByIds(Collections.singletonList("b1")))
        .thenReturn(Collections.singletonList(bug("b1", BugStatus.NOT_HANDLE.getType(), "it2")));
    when(bugRepository.batchUpdateProcessing(Collections.singletonList("b1"))).thenReturn(true);

    service.onCodeChangePublished(event);

    verify(bugRepository, never()).getNotCompleteBugs(anyList());
    verify(statusTransitionDomainService).assertCanTransit(BusinessStatusType.BUG,
        BugStatus.NOT_HANDLE.getType(), BugStatus.WORKING.getType(), StatusAction.SYSTEM_PUSH);
    verify(iterationService).autoStartIterations(BusinessStatusType.BUG,
        BugStatus.WORKING.getType(), Collections.singletonList("it2"));
    verifyNoInteractions(workTaskRepository);
  }

  private CodePushedEvent pushedEvent(RelationType relationType, List<String> ids) {
    Map<Integer, List<String>> relationMap = new HashMap<>();
    relationMap.put(relationType.getType(), ids);
    CodePushedEvent event = new CodePushedEvent();
    event.setServiceId("svc");
    event.setRelationMap(relationMap);
    return event;
  }

  private CodeChangePublishedEvent publishedEvent(RelationType relationType, List<String> ids,
      List<String> branches) {
    Map<Integer, List<String>> relationMap = new HashMap<>();
    relationMap.put(relationType.getType(), ids);
    CodeChangePublishedEvent event = new CodeChangePublishedEvent();
    event.setServiceId("svc");
    event.setRelationMap(relationMap);
    event.setPublishBranches(branches);
    return event;
  }

  private CodeChangeView change(String branch) {
    CodeChangeView view = new CodeChangeView();
    view.setChangeBranch(branch);
    return view;
  }

  private DemandBO demand(String demandId, Integer status, String iterationId) {
    DemandBO demand = new DemandBO();
    demand.setDemandId(demandId);
    demand.setStatus(status);
    demand.setIterationId(iterationId);
    return demand;
  }

  private BugBO bug(String bugId, Integer status, String iterationId) {
    BugBO bug = new BugBO();
    bug.setBugId(bugId);
    bug.setStatus(status);
    bug.setIterationId(iterationId);
    return bug;
  }

  private WorkTaskBO task(String taskId, Integer status) {
    WorkTaskBO task = new WorkTaskBO();
    task.setTaskId(taskId);
    task.setStatus(status);
    return task;
  }
}
