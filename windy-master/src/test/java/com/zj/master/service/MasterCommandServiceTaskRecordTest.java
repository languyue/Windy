package com.zj.master.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.feature.IFeatureHistoryCommandRepository;
import com.zj.domain.repository.feature.ITaskRecordCommandRepository;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.IApprovalRequestCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineDeploymentCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.service.IEnvironmentPortCommandRepository;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class MasterCommandServiceTaskRecordTest {

  private StubHandler taskRecordHandler;
  private StubHandler featureHistoryHandler;
  private MasterCommandService masterCommandService;

  @BeforeEach
  void setUp() {
    taskRecordHandler = new StubHandler();
    featureHistoryHandler = new StubHandler();
    masterCommandService = new MasterCommandService(
        stub(INodeRecordCommandRepository.class, new StubHandler()),
        stub(IApprovalRequestCommandRepository.class, new StubHandler()),
        stub(IPipelineHistoryCommandRepository.class, new StubHandler()),
        stub(ITaskRecordCommandRepository.class, taskRecordHandler),
        stub(IFeatureHistoryCommandRepository.class, featureHistoryHandler),
        stub(IUserQueryRepository.class, new StubHandler()),
        new UniqueIdService(), null,
        stub(IEnvironmentPortCommandRepository.class, new StubHandler()), null,
        stub(IPipelineNodeQueryRepository.class, new StubHandler()),
        stub(IPipelineActionQueryRepository.class, new StubHandler()),
        stub(ISubDispatchLogCommandRepository.class, new StubHandler()),
        stub(IDispatchLogCommandRepository.class, new StubHandler()),
        null,
        stub(IPipelineDeploymentCommandRepository.class, new StubHandler()));
  }

  @Test
  void deleteTaskRecordsShouldCleanFeatureHistoryBeforeTaskRecords() {
    taskRecordHandler.on("getTaskRecordsByIds", args -> Arrays.asList(
        record("r-1", ProcessStatus.SUCCESS.getType()),
        record("r-2", ProcessStatus.SUCCESS.getType())));
    featureHistoryHandler.on("deleteByRecordIds", args -> true);
    taskRecordHandler.on("batchDeleteTaskRecords", args -> {
      assertEquals(1, featureHistoryHandler.recordedCalls("deleteByRecordIds").size(),
          "必须先级联清理 feature_history 与 execute_record 再删任务记录");
      return true;
    });

    boolean result = masterCommandService.deleteTaskRecords(
        Arrays.asList("r-1", " r-2 ", "r-1", null, " "));

    assertTrue(result);
    List<Object[]> historyCalls = featureHistoryHandler.recordedCalls("deleteByRecordIds");
    assertEquals(1, historyCalls.size());
    assertEquals(Arrays.asList("r-1", "r-2"), historyCalls.get(0)[0]);
    List<Object[]> recordCalls = taskRecordHandler.recordedCalls("batchDeleteTaskRecords");
    assertEquals(1, recordCalls.size());
    assertEquals(Arrays.asList("r-1", "r-2"), recordCalls.get(0)[0]);
  }

  @Test
  void deleteTaskRecordsWithEmptyIdsShouldSkipPersistence() {
    assertTrue(masterCommandService.deleteTaskRecords(Collections.<String>emptyList()));
    assertTrue(masterCommandService.deleteTaskRecords(null));
    assertTrue(featureHistoryHandler.recordedCalls("deleteByRecordIds").isEmpty());
    assertTrue(taskRecordHandler.recordedCalls("batchDeleteTaskRecords").isEmpty());
  }

  @Test
  void deleteTaskRecordShouldKeepCascadeSemantics() {
    taskRecordHandler.on("getTaskRecord", args -> record("r-1", ProcessStatus.SUCCESS.getType()));
    featureHistoryHandler.on("deleteByRecordId", args -> true);
    taskRecordHandler.on("deleteTaskRecord", args -> {
      assertEquals(1, featureHistoryHandler.recordedCalls("deleteByRecordId").size(),
          "单条删除也必须先清理 feature_history 与 execute_record");
      return true;
    });

    assertTrue(masterCommandService.deleteTaskRecord("r-1"));
    assertEquals("r-1", featureHistoryHandler.recordedCalls("deleteByRecordId").get(0)[0]);
    assertEquals("r-1", taskRecordHandler.recordedCalls("deleteTaskRecord").get(0)[0]);
  }

  @Test
  void deleteTaskRecordsShouldRejectRunningRecord() {
    taskRecordHandler.on("getTaskRecordsByIds", args -> Arrays.asList(
        record("r-1", ProcessStatus.SUCCESS.getType()),
        record("r-2", ProcessStatus.RUNNING.getType())));

    ApiException exception = assertThrows(ApiException.class,
        () -> masterCommandService.deleteTaskRecords(Arrays.asList("r-1", "r-2")));

    assertEquals(ErrorCode.TASK_RECORD_IS_RUNNING.getCode(), exception.getCode());
    assertTrue(featureHistoryHandler.recordedCalls("deleteByRecordIds").isEmpty(),
        "存在运行中的记录时不能级联清理 feature_history");
    assertTrue(taskRecordHandler.recordedCalls("batchDeleteTaskRecords").isEmpty(),
        "存在运行中的记录时不能删除 task_record");
  }

  @Test
  void deleteTaskRecordShouldRejectRunningRecord() {
    taskRecordHandler.on("getTaskRecord", args -> record("r-1", ProcessStatus.RUNNING.getType()));

    ApiException exception = assertThrows(ApiException.class,
        () -> masterCommandService.deleteTaskRecord("r-1"));

    assertEquals(ErrorCode.TASK_RECORD_IS_RUNNING.getCode(), exception.getCode());
    assertTrue(featureHistoryHandler.recordedCalls("deleteByRecordId").isEmpty());
    assertTrue(taskRecordHandler.recordedCalls("deleteTaskRecord").isEmpty());
  }

  private static TaskRecordBO record(String recordId, Integer status) {
    TaskRecordBO taskRecord = new TaskRecordBO();
    taskRecord.setRecordId(recordId);
    taskRecord.setStatus(status);
    return taskRecord;
  }

  @SuppressWarnings("unchecked")
  private static <T> T stub(Class<T> type, StubHandler handler) {
    return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler);
  }

  private static Object defaultValue(Class<?> returnType) {
    if (!returnType.isPrimitive()) {
      return null;
    }
    if (returnType == boolean.class) {
      return false;
    }
    if (returnType == int.class) {
      return 0;
    }
    if (returnType == long.class) {
      return 0L;
    }
    if (returnType == double.class) {
      return 0d;
    }
    if (returnType == float.class) {
      return 0f;
    }
    if (returnType == short.class) {
      return (short) 0;
    }
    if (returnType == byte.class) {
      return (byte) 0;
    }
    if (returnType == char.class) {
      return (char) 0;
    }
    return null;
  }

  private static class StubHandler implements InvocationHandler {

    private final Map<String, Function<Object[], Object>> answers = new HashMap<>();
    private final Map<String, List<Object[]>> calls = new HashMap<>();

    StubHandler on(String method, Function<Object[], Object> answer) {
      answers.put(method, answer);
      return this;
    }

    List<Object[]> recordedCalls(String method) {
      return calls.getOrDefault(method, Collections.emptyList());
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      if (method.getDeclaringClass() == Object.class) {
        if ("toString".equals(method.getName())) {
          return "stub";
        }
        if ("hashCode".equals(method.getName())) {
          return System.identityHashCode(proxy);
        }
        if ("equals".equals(method.getName())) {
          return proxy == args[0];
        }
      }
      Object[] safeArgs = args == null ? new Object[0] : args;
      calls.computeIfAbsent(method.getName(), key -> new ArrayList<>()).add(safeArgs);
      Function<Object[], Object> answer = answers.get(method.getName());
      if (answer != null) {
        return answer.apply(safeArgs);
      }
      return defaultValue(method.getReturnType());
    }
  }
}
