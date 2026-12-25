package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.entity.bo.feature.TaskInfoBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.repository.feature.ITaskCommandRepository;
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
 * 用例任务服务测试：锁定列表运行态由最新任务记录推导、启动任务下发调度命令并在拒绝时报错、
 * 任务进度按执行历史成功率统计等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class TaskInfoServiceTest {

  @Mock
  private TaskRecordService taskRecordService;

  @Mock
  private FeatureHistoryService featureHistoryService;

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private ITaskCommandRepository taskRepository;

  @Mock
  private IMasterApi masterInvoker;

  @Mock
  private IAuthService authService;

  private TaskInfoService service;

  @BeforeEach
  void setUp() {
    service = new TaskInfoService(taskRecordService, featureHistoryService, uniqueIdService,
        taskRepository, masterInvoker, authService);
  }

  @Test
  void getTaskListShouldMarkRunningFlagFromTaskRecords() {
    TaskInfoBO task1 = task("t1", "任务1");
    TaskInfoBO task2 = task("t2", "任务2");
    PageSize<TaskInfoBO> page = new PageSize<>(Arrays.asList(task1, task2));
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(taskRepository.getFuzzTaskList("name", 1, 10, "u1", "svc")).thenReturn(page);
    when(taskRecordService.getTaskRecordsByTaskId("t1"))
        .thenReturn(Collections.singletonList(record("r1", ProcessStatus.SUCCESS.getType())));
    when(taskRecordService.getTaskRecordsByTaskId("t2"))
        .thenReturn(Arrays.asList(record("r2", ProcessStatus.SUCCESS.getType()),
            record("r3", ProcessStatus.RUNNING.getType())));

    PageSize<TaskInfoBO> result = service.getTaskList("name", 1, 10, "svc");

    assertEquals(page, result);
    assertFalse(result.getData().get(0).getIsRunning());
    assertTrue(result.getData().get(1).getIsRunning());
  }

  @Test
  void getTaskListShouldReturnEmptyDataWithoutQueryingRecords() {
    PageSize<TaskInfoBO> page = new PageSize<>(Collections.emptyList());
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(taskRepository.getFuzzTaskList(null, 1, 10, "u1", "svc")).thenReturn(page);

    PageSize<TaskInfoBO> result = service.getTaskList(null, 1, 10, "svc");

    assertTrue(result.getData().isEmpty());
    verifyNoInteractions(taskRecordService);
  }

  @Test
  void createTaskShouldGenerateIdAndBindCurrentUser() {
    when(uniqueIdService.getUniqueId()).thenReturn("t-new");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(taskRepository.createTask(any())).thenReturn(true);
    TaskInfoBO taskInfo = new TaskInfoBO();
    taskInfo.setTaskName("nightly");

    assertTrue(service.createTask(taskInfo));

    ArgumentCaptor<TaskInfoBO> captor = ArgumentCaptor.forClass(TaskInfoBO.class);
    verify(taskRepository).createTask(captor.capture());
    assertEquals("t-new", captor.getValue().getTaskId());
    assertEquals("u1", captor.getValue().getUserId());
    assertEquals("nightly", captor.getValue().getTaskName());
  }

  @Test
  void startTaskShouldThrowWhenTaskNotFound() {
    when(taskRepository.getTaskDetail("t1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.startTask("t1"));

    assertEquals("Feature.000010", exception.getCode());
    verifyNoInteractions(masterInvoker);
  }

  @Test
  void startTaskShouldDispatchTaskWithCurrentUserAndTaskName() {
    when(taskRepository.getTaskDetail("t1")).thenReturn(task("t1", "回归测试"));
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.accepted("rec-1"));

    assertEquals("rec-1", service.startTask("t1"));

    ArgumentCaptor<DispatchTaskModel> captor = ArgumentCaptor.forClass(DispatchTaskModel.class);
    verify(masterInvoker).runFeatureTask(captor.capture());
    DispatchTaskModel model = captor.getValue();
    assertEquals(LogType.FEATURE_TASK.getType(), model.getType());
    assertEquals("u1", model.getUser());
    assertEquals(Collections.singletonList("t1"), model.getSourceIds());
    assertEquals("回归测试", model.getSourceName());
  }

  @Test
  void startTaskShouldThrowWhenDispatchRejected() {
    when(taskRepository.getTaskDetail("t1")).thenReturn(task("t1", "回归测试"));
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.rejected("busy"));

    ApiException exception = assertThrows(ApiException.class, () -> service.startTask("t1"));

    assertEquals("Feature.000011", exception.getCode());
  }

  @Test
  void getTaskStatusShouldComputeSuccessPercentFromHistories() {
    when(taskRecordService.getTaskRecordsByTaskId("t1"))
        .thenReturn(Collections.singletonList(record("r1", ProcessStatus.SUCCESS.getType())));
    when(featureHistoryService.getHistories("r1")).thenReturn(Arrays.asList(
        history(ProcessStatus.SUCCESS.getType()), history(ProcessStatus.SUCCESS.getType()),
        history(ProcessStatus.FAIL.getType())));

    ResponseStatusModel status = service.getTaskStatus("t1");

    assertEquals(ProcessStatus.SUCCESS.getType(), status.getStatus());
    assertEquals(66, status.getData().getPercent());
    assertTrue(status.getMessage().contains("总任务数:3 成功数: 2"));
  }

  @Test
  void getTaskStatusShouldReportFullPercentWhenAllHistoriesSucceeded() {
    when(taskRecordService.getTaskRecordsByTaskId("t1"))
        .thenReturn(Collections.singletonList(record("r1", ProcessStatus.RUNNING.getType())));
    List<FeatureHistoryBO> histories = Arrays.asList(history(ProcessStatus.SUCCESS.getType()),
        history(ProcessStatus.SUCCESS.getType()));
    when(featureHistoryService.getHistories("r1")).thenReturn(histories);

    ResponseStatusModel status = service.getTaskStatus("t1");

    assertEquals(ProcessStatus.RUNNING.getType(), status.getStatus());
    assertEquals(100, status.getData().getPercent());
  }

  @Test
  void getTaskStatusShouldReportRunningWhenNoRecordsCreated() {
    when(taskRecordService.getTaskRecordsByTaskId("t1"))
        .thenReturn(Collections.emptyList());

    ResponseStatusModel status = service.getTaskStatus("t1");

    assertEquals(ProcessStatus.RUNNING.getType(), status.getStatus());
    assertEquals(0, status.getData().getPercent());
    verifyNoInteractions(featureHistoryService);
  }

  private TaskInfoBO task(String taskId, String taskName) {
    TaskInfoBO task = new TaskInfoBO();
    task.setTaskId(taskId);
    task.setTaskName(taskName);
    return task;
  }

  private TaskRecordBO record(String recordId, Integer status) {
    TaskRecordBO record = new TaskRecordBO();
    record.setRecordId(recordId);
    record.setStatus(status);
    return record;
  }

  private FeatureHistoryBO history(Integer executeStatus) {
    FeatureHistoryBO history = new FeatureHistoryBO();
    history.setExecuteStatus(executeStatus);
    return history;
  }
}
