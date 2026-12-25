package com.zj.master.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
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
import com.zj.master.dispatch.pipeline.PipelineExecuteProxy;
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

public class MasterCommandServicePrNodeTest {

  private StubHandler nodeRecordHandler;
  private StubHandler historyHandler;
  private StubHandler approvalHandler;
  private StubHandler nodeHandler;
  private StubHandler actionHandler;
  private StubHandler dispatchLogHandler;
  private StubHandler subLogHandler;
  private RecordingExecuteProxy pipelineExecuteProxy;
  private MasterCommandService masterCommandService;

  @BeforeEach
  void setUp() {
    nodeRecordHandler = new StubHandler();
    historyHandler = new StubHandler();
    approvalHandler = new StubHandler();
    nodeHandler = new StubHandler();
    actionHandler = new StubHandler();
    dispatchLogHandler = new StubHandler();
    subLogHandler = new StubHandler();
    pipelineExecuteProxy = new RecordingExecuteProxy();
    masterCommandService = new MasterCommandService(
        stub(INodeRecordCommandRepository.class, nodeRecordHandler),
        stub(IApprovalRequestCommandRepository.class, approvalHandler),
        stub(IPipelineHistoryCommandRepository.class, historyHandler),
        stub(ITaskRecordCommandRepository.class, new StubHandler()),
        stub(IFeatureHistoryCommandRepository.class, new StubHandler()),
        stub(IUserQueryRepository.class, new StubHandler()),
        new UniqueIdService(), null,
        stub(IEnvironmentPortCommandRepository.class, new StubHandler()), null,
        stub(IPipelineNodeQueryRepository.class, nodeHandler),
        stub(IPipelineActionQueryRepository.class, actionHandler),
        stub(ISubDispatchLogCommandRepository.class, subLogHandler),
        stub(IDispatchLogCommandRepository.class, dispatchLogHandler),
        pipelineExecuteProxy,
        stub(IPipelineDeploymentCommandRepository.class, new StubHandler()));
  }

  @Test
  void syncPrNodeSuccessShouldCompleteReviewNodeAndAdvance() {
    mockHistoryAndReviewNode();
    NodeRecordBO record = record("n-review", "r-1", ProcessStatus.RUNNING.getType());
    nodeRecordHandler.on("getRecordsByHistoryId",
        args -> Collections.singletonList(record));
    nodeRecordHandler.on("updateNodeRecordStatus", args -> true);
    List<String> messages = Collections.singletonList("PR审核通过：已通过CR 1/1");

    PrNodeSyncCommand command = command(ProcessStatus.SUCCESS, messages, false);
    boolean result = masterCommandService.syncPrNode(command);

    assertTrue(result);
    assertEquals(1, nodeRecordHandler.recordedCalls("updateNodeRecordStatus").size());
    Object[] updateArgs = nodeRecordHandler.recordedCalls("updateNodeRecordStatus").get(0);
    assertEquals("r-1", updateArgs[0]);
    assertEquals(ProcessStatus.SUCCESS.getType(), updateArgs[1]);
    assertEquals(messages, updateArgs[2]);
    assertEquals(1, pipelineExecuteProxy.statusChanges.size());
    assertEquals("r-1", pipelineExecuteProxy.statusChanges.get(0).getRecordId());
  }

  @Test
  void syncPrNodeStopShouldTerminateHistoryAndKeepPrMessage() {
    mockHistoryAndReviewNode();
    NodeRecordBO record = record("n-review", "r-1", ProcessStatus.RUNNING.getType());
    nodeRecordHandler.on("getRecordsByHistoryId",
        args -> Collections.singletonList(record));
    nodeRecordHandler.on("updateNodeRecordStatus", args -> true);
    List<String> messages = Collections.singletonList("PR已被 bob 关闭（动作：关闭PR，时间：2026-01-01 00:00:00）");

    PrNodeSyncCommand command = command(ProcessStatus.STOP, messages, true);
    boolean result = masterCommandService.syncPrNode(command);

    assertTrue(result);
    List<Object[]> updateCalls = nodeRecordHandler.recordedCalls("updateNodeRecordStatus");
    assertEquals(1, updateCalls.size());
    assertEquals("r-1", updateCalls.get(0)[0]);
    assertEquals(ProcessStatus.STOP.getType(), updateCalls.get(0)[1]);
    assertEquals(messages, updateCalls.get(0)[2]);
    assertTrue(pipelineExecuteProxy.statusChanges.isEmpty(),
        "终止历史不能触发后续节点推进");
  }

  @Test
  void syncPrNodeStopAfterPipelineFailedShouldStillMarkRunningPrNodeStopped() {
    mockHistoryAndReviewNode();
    historyHandler.on("getPipelineHistory", args -> {
      PipelineHistoryBO failed = new PipelineHistoryBO();
      failed.setHistoryId("h-1");
      failed.setPipelineId("p-1");
      failed.setPipelineStatus(ProcessStatus.FAIL.getType());
      return failed;
    });
    NodeRecordBO review = record("n-review", "r-1", ProcessStatus.RUNNING.getType());
    NodeRecordBO failedNode = record("n-test", "r-2", ProcessStatus.FAIL.getType());
    nodeRecordHandler.on("getRecordsByHistoryId", args -> Arrays.asList(review, failedNode));
    nodeRecordHandler.on("updateNodeRecordStatus", args -> true);
    List<String> messages = Collections.singletonList(
        "PR已被 bob 关闭（动作：关闭PR，时间：2026-01-01 00:00:00）");

    PrNodeSyncCommand command = command(ProcessStatus.STOP, messages, true);
    boolean result = masterCommandService.syncPrNode(command);

    assertTrue(result);
    List<Object[]> updateCalls = nodeRecordHandler.recordedCalls("updateNodeRecordStatus");
    assertEquals(1, updateCalls.size());
    assertEquals("r-1", updateCalls.get(0)[0]);
    assertEquals(ProcessStatus.STOP.getType(), updateCalls.get(0)[1]);
    assertEquals(messages, updateCalls.get(0)[2]);
    assertTrue(pipelineExecuteProxy.statusChanges.isEmpty(),
        "终止历史不能触发后续节点推进");
  }

  @Test
  void syncPrNodeRunningShouldOnlyUpdateRunningProgress() {
    mockHistoryAndReviewNode();
    NodeRecordBO record = record("n-review", "r-1", ProcessStatus.RUNNING.getType());
    nodeRecordHandler.on("getRecordsByHistoryId",
        args -> Collections.singletonList(record));
    nodeRecordHandler.on("updateNodeRecordStatus", args -> true);

    PrNodeSyncCommand command = command(ProcessStatus.RUNNING,
        Collections.singletonList("等待CR审核：已通过CR 0/1"), false);
    boolean result = masterCommandService.syncPrNode(command);

    assertTrue(result);
    List<Object[]> updateCalls = nodeRecordHandler.recordedCalls("updateNodeRecordStatus");
    assertEquals(1, updateCalls.size());
    assertEquals("r-1", updateCalls.get(0)[0]);
    assertEquals(ProcessStatus.RUNNING.getType(), updateCalls.get(0)[1]);
    assertEquals(Collections.singletonList("等待CR审核：已通过CR 0/1"), updateCalls.get(0)[2]);
    assertTrue(pipelineExecuteProxy.statusChanges.isEmpty(),
        "运行中进度更新不能推进后续节点");
  }

  @Test
  void deletePipelineHistoryShouldCleanApprovalsBeforeDeletingHistories() {
    PipelineHistoryBO first = new PipelineHistoryBO();
    first.setHistoryId("h-1");
    PipelineHistoryBO second = new PipelineHistoryBO();
    second.setHistoryId("h-2");
    historyHandler.on("listPipelineHistories", args -> Arrays.asList(first, second));
    historyHandler.on("deleteByPipelineId", args -> {
      assertEquals(2, approvalHandler.recordedCalls("deleteByHistoryId").size(),
          "审批工单必须在删除历史前按 historyId 清理");
      return true;
    });

    boolean result = masterCommandService.deletePipelineHistory("p-1");

    assertTrue(result);
    List<Object[]> approvalCalls = approvalHandler.recordedCalls("deleteByHistoryId");
    assertEquals(2, approvalCalls.size());
    assertEquals("h-1", approvalCalls.get(0)[0]);
    assertEquals("h-2", approvalCalls.get(1)[0]);
    assertEquals(1, historyHandler.recordedCalls("deleteByPipelineId").size());
  }

  private void mockHistoryAndReviewNode() {
    PipelineHistoryBO history = new PipelineHistoryBO();
    history.setHistoryId("h-1");
    history.setPipelineId("p-1");
    history.setPipelineStatus(ProcessStatus.RUNNING.getType());
    historyHandler.on("getPipelineHistory", args -> history);
    PipelineNodeBO node = new PipelineNodeBO();
    node.setNodeId("n-review");
    ConfigDetail detail = new ConfigDetail();
    detail.setActionId("a-review");
    node.setConfigDetail(detail);
    nodeHandler.on("getPipelineNodes", args -> Collections.singletonList(node));
    PipelineActionBO action = new PipelineActionBO();
    action.setActionId("a-review");
    action.setExecuteType("PR_REVIEW");
    actionHandler.on("getAction", args -> action);
  }

  private NodeRecordBO record(String nodeId, String recordId, Integer status) {
    NodeRecordBO record = new NodeRecordBO();
    record.setNodeId(nodeId);
    record.setRecordId(recordId);
    record.setHistoryId("h-1");
    record.setStatus(status);
    return record;
  }

  private PrNodeSyncCommand command(ProcessStatus status, List<String> messages,
      boolean terminate) {
    PrNodeSyncCommand command = new PrNodeSyncCommand();
    command.setHistoryId("h-1");
    command.setPrId("pr-1");
    command.setServiceId("svc-1");
    command.setExecuteType("PR_REVIEW");
    command.setStatus(status.getType());
    command.setMessageList(messages);
    command.setTerminateHistory(terminate);
    return command;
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

  private static class RecordingExecuteProxy extends PipelineExecuteProxy {

    private final List<NodeRecordBO> statusChanges = new ArrayList<>();

    RecordingExecuteProxy() {
      super(null, null, null, null, Collections.emptyList(), null, null, null, null, null, null,
          null, null, null);
    }

    @Override
    public void statusChange(NodeRecordBO nodeRecord) {
      statusChanges.add(nodeRecord);
    }
  }
}
