package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.model.rpc.command.TaskRecordCommand;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.domain.entity.bo.feature.TestCaseBO;
import com.zj.domain.entity.enums.TaskRecordType;
import com.zj.domain.repository.feature.IFeatureQueryRepository;
import com.zj.domain.repository.feature.ITestCaseCommandRepository;
import com.zj.domain.repository.feature.ITestCaseConfigCommandRepository;
import com.zj.feature.entity.BatchExecuteFeature;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 测试集服务测试：锁定创建测试集绑定当前用户与生成ID、存在用例时禁止删除测试集，
 * 以及批量执行先向 master 申请临时任务记录再按执行记录触发调度等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class TestCaseServiceTest {

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private ITestCaseCommandRepository testCaseRepository;

  @Mock
  private ITestCaseConfigCommandRepository testCaseConfigRepository;

  @Mock
  private IFeatureQueryRepository featureRepository;

  @Mock
  private IMasterCommand masterCommand;

  @Mock
  private IAuthService authService;

  @Mock
  private IMasterApi masterInvoker;

  private TestCaseService service;

  @BeforeEach
  void setUp() {
    service = new TestCaseService(uniqueIdService, testCaseRepository, testCaseConfigRepository,
        featureRepository, masterCommand, authService, masterInvoker);
  }

  @Test
  void createTestCaseShouldReturnGeneratedIdWhenSaved() {
    when(uniqueIdService.getUniqueId()).thenReturn("c-new");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(testCaseRepository.saveCase(any())).thenReturn(true);
    TestCaseBO testCase = new TestCaseBO();
    testCase.setTestCaseName("回归用例");

    assertEquals("c-new", service.createTestCase(testCase));

    ArgumentCaptor<TestCaseBO> captor = ArgumentCaptor.forClass(TestCaseBO.class);
    verify(testCaseRepository).saveCase(captor.capture());
    assertEquals("c-new", captor.getValue().getTestCaseId());
    assertEquals("u1", captor.getValue().getUserId());
  }

  @Test
  void createTestCaseShouldReturnEmptyWhenSaveFails() {
    when(uniqueIdService.getUniqueId()).thenReturn("c-new");
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(testCaseRepository.saveCase(any())).thenReturn(false);

    assertEquals("", service.createTestCase(new TestCaseBO()));
  }

  @Test
  void updateTestCaseShouldSetUpdateTimeAndDelegate() {
    when(testCaseRepository.updateCase(any())).thenReturn(true);
    TestCaseBO testCase = new TestCaseBO();
    testCase.setTestCaseId("c1");

    assertTrue(service.updateTestCase(testCase));

    ArgumentCaptor<TestCaseBO> captor = ArgumentCaptor.forClass(TestCaseBO.class);
    verify(testCaseRepository).updateCase(captor.capture());
    assertNotNull(captor.getValue().getUpdateTime());
  }

  @Test
  void deleteTestCaseShouldRejectWhenCaseHasFeatures() {
    when(featureRepository.queryFeatureList("c1"))
        .thenReturn(Collections.singletonList(new FeatureInfoBO()));

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteTestCase("c1"));

    assertEquals("Feature.000014", exception.getCode());
    verifyNoInteractions(testCaseConfigRepository, testCaseRepository);
  }

  @Test
  void deleteTestCaseShouldDeleteConfigsAndTestCase() {
    when(featureRepository.queryFeatureList("c1")).thenReturn(Collections.emptyList());
    when(testCaseConfigRepository.deleteByCaseId("c1")).thenReturn(true);
    when(testCaseRepository.deleteTestCase("c1")).thenReturn(true);

    assertTrue(service.deleteTestCase("c1"));

    verify(testCaseConfigRepository).deleteByCaseId("c1");
    verify(testCaseRepository).deleteTestCase("c1");
  }

  @Test
  void executeFeatureShouldReturnFalseWhenCreateRecordFails() {
    when(authService.getUserDetail()).thenReturn(UserDetail.builder().nickName("张三").build());
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(masterCommand.createTaskRecord(any())).thenReturn("");

    assertFalse(service.executeFeature("c1", batchExecute()));

    verifyNoInteractions(masterInvoker);
  }

  @Test
  void executeFeatureShouldCreateTempRecordThenDispatchFeatures() {
    when(authService.getUserDetail()).thenReturn(UserDetail.builder().nickName("张三").build());
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(masterCommand.createTaskRecord(any())).thenReturn("r1");
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.accepted("r1"));

    assertTrue(service.executeFeature("c1", batchExecute()));

    ArgumentCaptor<TaskRecordCommand> commandCaptor = ArgumentCaptor.forClass(TaskRecordCommand.class);
    verify(masterCommand).createTaskRecord(commandCaptor.capture());
    TaskRecordCommand command = commandCaptor.getValue();
    assertEquals("c1", command.getTriggerId());
    assertEquals("c1", command.getTestCaseId());
    assertEquals(TaskRecordType.TEMP_TASK.getType(), command.getType());
    assertEquals(ProcessStatus.RUNNING.getType(), command.getStatus());
    assertEquals("批量执行 张三", command.getTaskName());
    assertEquals("u1", command.getUserId());
    assertEquals(Arrays.asList("f1", "f2"), command.getTaskConfig().getFeatureIds());

    ArgumentCaptor<DispatchTaskModel> modelCaptor = ArgumentCaptor.forClass(DispatchTaskModel.class);
    verify(masterInvoker).runFeatureTask(modelCaptor.capture());
    DispatchTaskModel model = modelCaptor.getValue();
    assertEquals(LogType.FEATURE.getType(), model.getType());
    assertEquals(Arrays.asList("f1", "f2"), model.getSourceIds());
    assertEquals("批量执行 张三", model.getSourceName());
    assertEquals(Collections.singletonList("r1"), model.getTriggerIds());
  }

  @Test
  void executeFeatureShouldReturnFalseWhenDispatchRejected() {
    when(authService.getUserDetail()).thenReturn(UserDetail.builder().nickName("张三").build());
    when(authService.getCurrentUserId()).thenReturn("u1");
    when(masterCommand.createTaskRecord(any())).thenReturn("r1");
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.rejected("busy"));

    assertFalse(service.executeFeature("c1", batchExecute()));

    verify(masterInvoker).runFeatureTask(any());
  }

  private BatchExecuteFeature batchExecute() {
    BatchExecuteFeature batch = new BatchExecuteFeature();
    batch.setFeatureIds(Arrays.asList("f1", "f2"));
    return batch;
  }
}
