package com.zj.demand.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.interaction.relation.RelationTargetView;
import com.zj.domain.entity.bo.demand.BugBO;
import com.zj.domain.entity.bo.demand.DemandBO;
import com.zj.domain.entity.bo.demand.WorkTaskBO;
import com.zj.domain.entity.enums.RelationType;
import com.zj.domain.repository.demand.IBugQueryRepository;
import com.zj.domain.repository.demand.IDemandQueryRepository;
import com.zj.domain.repository.demand.IWorkTaskQueryRepository;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 关系目标只读检索测试：锁定缺陷-需求-工作项的聚合顺序，以及任一仓储异常时整体降级为空结果。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class RelationTargetReaderTest {

  @Mock
  private IBugQueryRepository bugRepository;

  @Mock
  private IDemandQueryRepository demandRepository;

  @Mock
  private IWorkTaskQueryRepository workTaskRepository;

  private RelationTargetReader reader;

  @BeforeEach
  void setUp() {
    reader = new RelationTargetReader(bugRepository, demandRepository, workTaskRepository);
  }

  @Test
  void searchByNameShouldAggregateBugsDemandsAndWorksInOrder() {
    BugBO bug = new BugBO();
    bug.setBugId("b1");
    bug.setBugName("支付缺陷");
    DemandBO demand = new DemandBO();
    demand.setDemandId("d1");
    demand.setDemandName("支付需求");
    WorkTaskBO task = new WorkTaskBO();
    task.setTaskId("w1");
    task.setTaskName("支付任务");
    when(bugRepository.getBugsFuzzyByName("支付")).thenReturn(Collections.singletonList(bug));
    when(demandRepository.getDemandsByFuzzName("支付")).thenReturn(Collections.singletonList(demand));
    when(workTaskRepository.getWorkTaskByName("支付")).thenReturn(Collections.singletonList(task));

    List<RelationTargetView> views = reader.searchByName("支付");

    assertEquals(3, views.size());
    assertEquals("b1", views.get(0).getRelationId());
    assertEquals(RelationType.BUG.getType(), views.get(0).getRelationType());
    assertEquals("支付缺陷", views.get(0).getRelationName());
    assertEquals("d1", views.get(1).getRelationId());
    assertEquals(RelationType.DEMAND.getType(), views.get(1).getRelationType());
    assertEquals("支付需求", views.get(1).getRelationName());
    assertEquals("w1", views.get(2).getRelationId());
    assertEquals(RelationType.WORK.getType(), views.get(2).getRelationType());
    assertEquals("支付任务", views.get(2).getRelationName());
  }

  @Test
  void searchByNameShouldReturnEmptyWhenNothingMatched() {
    when(bugRepository.getBugsFuzzyByName("none")).thenReturn(Collections.emptyList());
    when(demandRepository.getDemandsByFuzzName("none")).thenReturn(Collections.emptyList());
    when(workTaskRepository.getWorkTaskByName("none")).thenReturn(Collections.emptyList());

    assertTrue(reader.searchByName("none").isEmpty());
  }

  @Test
  void searchByNameShouldSwallowFirstRepositoryErrorAndReturnEmpty() {
    when(bugRepository.getBugsFuzzyByName("支付")).thenThrow(new RuntimeException("db error"));

    assertTrue(reader.searchByName("支付").isEmpty());
    verifyNoInteractions(demandRepository, workTaskRepository);
  }

  @Test
  void searchByNameShouldDiscardPartialResultWhenLaterRepositoryThrows() {
    BugBO bug = new BugBO();
    bug.setBugId("b1");
    bug.setBugName("支付缺陷");
    when(bugRepository.getBugsFuzzyByName("支付")).thenReturn(Collections.singletonList(bug));
    when(demandRepository.getDemandsByFuzzName("支付")).thenThrow(new RuntimeException("db error"));

    assertTrue(reader.searchByName("支付").isEmpty());
    verify(workTaskRepository, never()).getWorkTaskByName(anyString());
  }
}
