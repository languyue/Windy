package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.enums.FeatureStatus;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.repository.feature.ITaskRecordQueryRepository;
import com.zj.feature.entity.HistoryNodeDto;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 任务执行记录服务测试：锁定运行中记录不可删除、批量删除的清洗去重与运行态拦截、
 * 删除命令统一下发 master，以及执行历史树按 sortOrder 组装并合并历史状态等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class TaskRecordServiceTest {

  @Mock
  private FeatureHistoryService featureHistoryService;

  @Mock
  private FeatureService featureService;

  @Mock
  private ITaskRecordQueryRepository taskRecordRepository;

  @Mock
  private IMasterCommand masterCommand;

  @Mock
  private IAuthService authService;

  private TaskRecordService service;

  @BeforeEach
  void setUp() {
    service = new TaskRecordService(featureHistoryService, featureService, taskRecordRepository,
        masterCommand, authService);
  }

  @Test
  void getTaskRecordPageShouldQueryWithCurrentUser() {
    PageSize<TaskRecordBO> page = new PageSize<>(Collections.singletonList(record("r1", 1)));
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(taskRecordRepository.getTaskRecordPage(1, 10, "u1")).thenReturn(page);

    assertEquals(page, service.getTaskRecordPage(1, 10));
  }

  @Test
  void deleteTaskRecordShouldReturnTrueWhenRecordMissing() {
    when(taskRecordRepository.getTaskRecord("r1")).thenReturn(null);

    assertTrue(service.deleteTaskRecord("r1"));

    verifyNoInteractions(masterCommand);
  }

  @Test
  void deleteTaskRecordShouldRejectRunningRecord() {
    when(taskRecordRepository.getTaskRecord("r1"))
        .thenReturn(record("r1", ProcessStatus.RUNNING.getType()));

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteTaskRecord("r1"));

    assertEquals("Feature.000016", exception.getCode());
    verifyNoInteractions(masterCommand);
  }

  @Test
  void deleteTaskRecordShouldSendDeleteCommandForFinishedRecord() {
    when(taskRecordRepository.getTaskRecord("r1"))
        .thenReturn(record("r1", ProcessStatus.SUCCESS.getType()));
    when(masterCommand.deleteTaskRecord("r1")).thenReturn(true);

    assertTrue(service.deleteTaskRecord("r1"));

    verify(masterCommand).deleteTaskRecord("r1");
  }

  @Test
  void batchDeleteTaskRecordsShouldReturnTrueForEmptyInput() {
    assertTrue(service.batchDeleteTaskRecords(null));
    assertTrue(service.batchDeleteTaskRecords(Collections.emptyList()));

    verifyNoInteractions(taskRecordRepository, masterCommand);
  }

  @Test
  void batchDeleteTaskRecordsShouldReturnTrueWhenAllIdsBlank() {
    assertTrue(service.batchDeleteTaskRecords(Arrays.asList(null, " ", "")));

    verifyNoInteractions(taskRecordRepository, masterCommand);
  }

  @Test
  void batchDeleteTaskRecordsShouldTrimDistinctAndDeleteViaMaster() {
    when(taskRecordRepository.getTaskRecordsByIds(Arrays.asList("r1", "r2")))
        .thenReturn(Collections.singletonList(record("r1", ProcessStatus.SUCCESS.getType())));
    when(masterCommand.deleteTaskRecords(Arrays.asList("r1", "r2"))).thenReturn(true);

    assertTrue(service.batchDeleteTaskRecords(Arrays.asList(" r1 ", "r1", "r2")));

    verify(masterCommand).deleteTaskRecords(Arrays.asList("r1", "r2"));
  }

  @Test
  void batchDeleteTaskRecordsShouldRejectWhenAnyRecordRunning() {
    when(taskRecordRepository.getTaskRecordsByIds(Arrays.asList("r1", "r2")))
        .thenReturn(Arrays.asList(record("r1", ProcessStatus.SUCCESS.getType()),
            record("r2", ProcessStatus.RUNNING.getType())));

    ApiException exception = assertThrows(ApiException.class,
        () -> service.batchDeleteTaskRecords(Arrays.asList("r1", "r2")));

    assertEquals("Feature.000016", exception.getCode());
    verifyNoInteractions(masterCommand);
  }

  @Test
  void batchDeleteTaskRecordsShouldDeleteWhenNoRecordsFound() {
    when(taskRecordRepository.getTaskRecordsByIds(Collections.singletonList("r1")))
        .thenReturn(Collections.emptyList());
    when(masterCommand.deleteTaskRecords(Collections.singletonList("r1"))).thenReturn(true);

    assertTrue(service.batchDeleteTaskRecords(Collections.singletonList("r1")));
  }

  @Test
  void getTaskFeatureHistoryTreeShouldReturnEmptyWhenNoHistories() {
    when(featureHistoryService.getHistories("r1")).thenReturn(Collections.emptyList());

    assertTrue(service.getTaskFeatureHistoryTree("r1").isEmpty());

    verify(taskRecordRepository, never()).getTaskRecord(any());
  }

  @Test
  void getTaskFeatureHistoryTreeShouldBuildNestedTreeWithHistoryAndSkipFlag() {
    FeatureHistoryBO history = new FeatureHistoryBO();
    history.setHistoryId("h1");
    history.setFeatureId("f1");
    history.setExecuteStatus(ProcessStatus.SUCCESS.getType());
    when(featureHistoryService.getHistories("r1")).thenReturn(Collections.singletonList(history));

    TaskRecordBO taskRecord = record("r1", ProcessStatus.SUCCESS.getType());
    taskRecord.setTestCaseId("c1");
    when(taskRecordRepository.getTaskRecord("r1")).thenReturn(taskRecord);
    when(featureService.queryFeatureList("c1")).thenReturn(Arrays.asList(
        feature("f2", "用例2", "dir1", 1, FeatureStatus.DISABLE.getType()),
        feature("dir1", "目录", null, 2, FeatureStatus.NORMAL.getType()),
        feature("f1", "用例1", "dir1", 2, FeatureStatus.NORMAL.getType())));

    List<HistoryNodeDto> roots = service.getTaskFeatureHistoryTree("r1");

    assertEquals(1, roots.size());
    HistoryNodeDto dirNode = roots.get(0);
    assertEquals("dir1", dirNode.getFeatureId());
    assertEquals("r1", dirNode.getRecordId());
    assertFalse(dirNode.isSkip());
    assertNull(dirNode.getHistoryId());
    assertEquals(2, dirNode.getChildren().size());

    HistoryNodeDto disabledNode = dirNode.getChildren().get(0);
    assertEquals("f2", disabledNode.getFeatureId());
    assertTrue(disabledNode.isSkip());
    assertNull(disabledNode.getHistoryId());
    assertNull(disabledNode.getExecuteStatus());

    HistoryNodeDto normalNode = dirNode.getChildren().get(1);
    assertEquals("f1", normalNode.getFeatureId());
    assertFalse(normalNode.isSkip());
    assertEquals("h1", normalNode.getHistoryId());
    assertEquals(ProcessStatus.SUCCESS.getType(), normalNode.getExecuteStatus());
  }

  @Test
  void stopTaskRecordShouldSendDeleteCommandToMaster() {
    when(masterCommand.deleteTaskRecord("r1")).thenReturn(true);

    assertTrue(service.stopTaskRecord("r1"));

    verify(masterCommand).deleteTaskRecord("r1");
  }

  @Test
  void getTaskFeatureHistoriesShouldDelegateToHistoryService() {
    List<FeatureHistoryBO> histories = Collections.singletonList(new FeatureHistoryBO());
    when(featureHistoryService.getHistories("r1")).thenReturn(histories);

    assertEquals(histories, service.getTaskFeatureHistories("r1"));
  }

  private TaskRecordBO record(String recordId, Integer status) {
    TaskRecordBO record = new TaskRecordBO();
    record.setRecordId(recordId);
    record.setStatus(status);
    return record;
  }

  private FeatureInfoBO feature(String featureId, String featureName, String parentId, Integer sortOrder,
      Integer status) {
    FeatureInfoBO feature = new FeatureInfoBO();
    feature.setFeatureId(featureId);
    feature.setFeatureName(featureName);
    feature.setParentId(parentId);
    feature.setSortOrder(sortOrder);
    feature.setStatus(status);
    return feature;
  }
}
