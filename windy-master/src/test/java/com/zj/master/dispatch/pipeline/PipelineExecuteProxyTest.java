package com.zj.master.dispatch.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.common.enums.ExecuteType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.model.pr.PrNodeRequest;
import com.zj.contract.model.pr.PrNodeSyncResult;
import com.zj.contract.rpc.IClientInvoker;
import com.zj.contract.rpc.IConsoleInvoker;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.log.DispatchLogBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.log.IDispatchLogQueryRepository;
import com.zj.domain.repository.log.ISubDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.master.dispatch.DispatchMetrics;
import com.zj.master.dispatch.MasterAddressResolver;
import com.zj.master.dispatch.listener.InternalEventFactory;
import com.zj.master.dispatch.pipeline.listener.IPipelineEndListener;
import com.zj.master.dispatch.pipeline.recovery.ClientInstanceDirectory;
import com.zj.master.dispatch.pipeline.recovery.InFlightNodeRegistry;
import com.zj.master.entity.vo.NodeStatusChange;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PipelineExecuteProxyTest {

  private NodeStore nodeStore;
  private HistoryStore historyStore;
  private StubHandler clientHandler;
  private StubHandler consoleHandler;
  private StubHandler subLogHandler;
  private StubHandler pipelineNodeHandler;
  private List<PipelineNodeBO> pipelineNodes;
  private List<String> dispatchedToClient;
  private List<PrNodeRequest> reviewRequests;
  private List<PrNodeRequest> mergeRequests;
  private List<NodeStatusChange> ends;
  private boolean clientRunSuccess;
  private PrNodeSyncResult reviewResult;
  private PrNodeSyncResult mergeResult;
  private PipelineExecuteProxy proxy;

  @BeforeEach
  void setUp() {
    nodeStore = new NodeStore();
    historyStore = new HistoryStore();
    pipelineNodes = new ArrayList<>();
    dispatchedToClient = new ArrayList<>();
    reviewRequests = new ArrayList<>();
    mergeRequests = new ArrayList<>();
    ends = new ArrayList<>();
    clientRunSuccess = true;
    reviewResult = null;
    mergeResult = null;

    clientHandler = new StubHandler().on("runPipelineTask", args -> {
      TaskNode taskNode = (TaskNode) args[0];
      dispatchedToClient.add(taskNode.getNodeId());
      return clientRunSuccess;
    });
    consoleHandler = new StubHandler()
        .on("syncPrReview", args -> {
          reviewRequests.add((PrNodeRequest) args[0]);
          return reviewResult;
        })
        .on("mergePr", args -> {
          mergeRequests.add((PrNodeRequest) args[0]);
          return mergeResult;
        });
    subLogHandler = new StubHandler();
    DispatchLogBO dispatchLog = new DispatchLogBO();
    dispatchLog.setLogId("log-1");
    StubHandler dispatchLogQueryHandler = new StubHandler()
        .on("getDispatchLogBySourceRecordId", args -> dispatchLog);
    pipelineNodeHandler = new StubHandler()
        .on("getPipelineNode", args -> pipelineNodes.stream()
            .filter(node -> Objects.equals(node.getNodeId(), args[0]))
            .findFirst().orElse(null))
        .on("getPipelineNodes", args -> pipelineNodes);

    StubHandler dispatchLogCommandHandler = new StubHandler()
        .on("updateLogStatus", args -> true);
    IPipelineNodeQueryRepository pipelineNodeRepository =
        stub(IPipelineNodeQueryRepository.class, pipelineNodeHandler);
    INodeRecordCommandRepository nodeRecordRepository =
        stub(INodeRecordCommandRepository.class, nodeStore);
    IPipelineHistoryCommandRepository historyRepository =
        stub(IPipelineHistoryCommandRepository.class, historyStore);
    PipelineEndProcessor endProcessor = new PipelineEndProcessor(
        pipelineNodeRepository,
        stub(INodeRecordQueryRepository.class, nodeStore),
        stub(IDispatchLogCommandRepository.class, dispatchLogCommandHandler),
        historyRepository,
        Collections.<IPipelineEndListener>singletonList(change -> ends.add(change)));
    proxy = new PipelineExecuteProxy(
        Runnable::run,
        nodeRecordRepository,
        historyRepository,
        endProcessor,
        Collections.emptyList(),
        stub(IClientInvoker.class, clientHandler),
        new DispatchMetrics(),
        stub(ISubDispatchLogCommandRepository.class, subLogHandler),
        stub(IDispatchLogQueryRepository.class, dispatchLogQueryHandler),
        stub(IConsoleInvoker.class, consoleHandler),
        new UniqueIdService(),
        new MasterAddressResolver(null, 8080),
        new InFlightNodeRegistry(),
        new ClientInstanceDirectory(null));
  }

  @Test
  void parallelNodeDispatchesImmediatelyAndSerialWaitsAllPredecessors() {
    registerPipelineNode("n-a");
    registerPipelineNode("n-b");
    registerPipelineNode("n-c");
    PipelineTask task = task(
        node("n-a", ExecuteType.BUILD.name(), false),
        node("n-b", ExecuteType.BUILD.name(), true),
        node("n-c", ExecuteType.BUILD.name(), false));

    proxy.runTask(task);

    assertEquals(Arrays.asList("n-a", "n-b"), dispatchedToClient);
    assertEquals(1, proxy.getTaskSize());
    assertEquals(2, proxy.getRunningNodeCount());

    NodeRecordBO recordA = nodeStore.ensureRecord("h-1", "n-a");
    NodeRecordBO recordB = nodeStore.ensureRecord("h-1", "n-b");
    completeNode(recordA, ProcessStatus.SUCCESS);
    // 同一节点重复终态回调必须幂等
    proxy.statusChange(recordA);

    assertEquals(Arrays.asList("n-a", "n-b"), dispatchedToClient, "并行节点未完成时串行节点不能下发");
    assertTrue(historyStore.statusUpdates.isEmpty());
    assertEquals(1, proxy.getRunningNodeCount());

    completeNode(recordB, ProcessStatus.SUCCESS);

    assertEquals(Arrays.asList("n-a", "n-b", "n-c"), dispatchedToClient);
    assertTrue(historyStore.statusUpdates.isEmpty(), "流水线还有未完成节点");
    assertEquals(1, proxy.getRunningNodeCount());

    NodeRecordBO recordC = nodeStore.ensureRecord("h-1", "n-c");
    completeNode(recordC, ProcessStatus.SUCCESS);

    assertEquals(Collections.singletonList(type(ProcessStatus.SUCCESS)), historyStore.statusUpdates);
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.SUCCESS, ends.get(0).getProcessStatus());
    assertEquals(0, proxy.getRunningNodeCount());
    assertEquals(0, proxy.getTaskSize());
  }

  @Test
  void nodeFailureShouldOnlyAffectFailedNodeAndPipeline() {
    registerPipelineNode("n-a");
    registerPipelineNode("n-b");
    registerPipelineNode("n-c");
    PipelineTask task = task(
        node("n-a", ExecuteType.BUILD.name(), false),
        node("n-b", ExecuteType.BUILD.name(), true),
        node("n-c", ExecuteType.BUILD.name(), false));
    proxy.runTask(task);
    assertEquals(Arrays.asList("n-a", "n-b"), dispatchedToClient);

    NodeRecordBO recordA = nodeStore.ensureRecord("h-1", "n-a");
    NodeRecordBO recordB = nodeStore.ensureRecord("h-1", "n-b");
    completeNode(recordA, ProcessStatus.FAIL);

    assertEquals(type(ProcessStatus.FAIL), historyStore.history.getPipelineStatus());
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.FAIL, ends.get(0).getProcessStatus());
    assertEquals(0, nodeStore.updateRunningCalls.size(), "节点失败不能批量改写其他节点状态");
    assertEquals(type(ProcessStatus.RUNNING), recordB.getStatus(), "其他运行中节点状态保持不变");
    assertEquals(0, clientHandler.recordedCalls("stopTaskLoopQuery").size(),
        "节点失败不能通知client停止其他节点执行");
    List<Object[]> subLogCalls = subLogHandler.recordedCalls("updateLogStatus");
    assertTrue(subLogCalls.stream().anyMatch(call -> Objects.equals("n-a", call[1])
        && Objects.equals(type(ProcessStatus.FAIL), call[2])));
    assertFalse(subLogCalls.stream().anyMatch(call -> Objects.equals("n-b", call[1])),
        "节点失败不能改写其他节点的子任务日志");
    assertEquals(Arrays.asList("n-a", "n-b"), dispatchedToClient, "节点失败后不能再下发后续节点");
    assertFalse(proxy.isExitTask("h-1"));
    assertEquals(0, proxy.getRunningNodeCount());
    assertEquals(0, proxy.getTaskSize());

    // 其他节点迟到回调只保留其自身终态，不推进后续节点，也不重复结束流水线
    int endSize = ends.size();
    completeNode(recordB, ProcessStatus.SUCCESS);
    assertEquals(type(ProcessStatus.SUCCESS), recordB.getStatus());
    assertEquals(endSize, ends.size());
    assertEquals(Arrays.asList("n-a", "n-b"), dispatchedToClient);
  }

  @Test
  void dispatchFailureShouldFailPipelineAndNotDispatchNextNode() {
    clientRunSuccess = false;
    registerPipelineNode("n-a");
    registerPipelineNode("n-b");
    PipelineTask task = task(
        node("n-a", ExecuteType.BUILD.name(), false),
        node("n-b", ExecuteType.BUILD.name(), false));

    proxy.runTask(task);

    assertEquals(Collections.singletonList("n-a"), dispatchedToClient);
    assertEquals(type(ProcessStatus.FAIL), historyStore.history.getPipelineStatus());
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.FAIL, ends.get(0).getProcessStatus());
    assertEquals(0, nodeStore.updateRunningCalls.size(), "下发失败不能改写其他节点状态");
    assertEquals(0, clientHandler.recordedCalls("stopTaskLoopQuery").size());
    assertFalse(proxy.isExitTask("h-1"));
    assertEquals(0, proxy.getRunningNodeCount());
    assertEquals(0, proxy.getTaskSize());
  }

  @Test
  void prReviewWaitThenWebhookSuccessShouldAdvanceToMergeNode() {
    registerPipelineNode("n-review");
    registerPipelineNode("n-merge");
    reviewResult = result(true, null,
        Collections.singletonList("等待CR审核：已通过CR 0/1"), false);
    mergeResult = result(true, ProcessStatus.SUCCESS.getType(),
        Collections.singletonList("PR已合并（合并人：alice，时间：2026-01-01 10:00:00）"), false);

    PipelineTask task = task(
        prNode("n-review", ExecuteType.PR_REVIEW.name(), false),
        prNode("n-merge", ExecuteType.PR_MERGE.name(), false));
    proxy.runTask(task);

    assertTrue(dispatchedToClient.isEmpty(), "PR节点由master直连console，不下发client");
    assertEquals(1, reviewRequests.size());
    PrNodeRequest reviewRequest = reviewRequests.get(0);
    assertEquals("pr-1", reviewRequest.getPrId());
    assertEquals("h-1", reviewRequest.getHistoryId());
    assertEquals("n-review", reviewRequest.getNodeId());
    assertEquals("alice", reviewRequest.getOperator());
    assertTrue(mergeRequests.isEmpty(), "CR未通过前不能执行合并节点");
    assertEquals(1, proxy.getRunningNodeCount());

    NodeRecordBO reviewRecord = nodeStore.recordByNode("n-review");
    assertNotNull(reviewRecord);
    assertEquals(type(ProcessStatus.RUNNING), reviewRecord.getStatus());
    assertEquals(Collections.singletonList("等待CR审核：已通过CR 0/1"), reviewRecord.getResult());
    assertTrue(historyStore.statusUpdates.isEmpty());

    // webhook或手动刷新同步审核通过后推进合并节点
    completeNode(reviewRecord, ProcessStatus.SUCCESS);

    assertEquals(1, mergeRequests.size());
    assertEquals("n-merge", mergeRequests.get(0).getNodeId());
    NodeRecordBO mergeRecord = nodeStore.recordByNode("n-merge");
    assertNotNull(mergeRecord);
    assertEquals(type(ProcessStatus.SUCCESS), mergeRecord.getStatus());
    assertEquals(Collections.singletonList("PR已合并（合并人：alice，时间：2026-01-01 10:00:00）"),
        mergeRecord.getResult());
    assertEquals(Collections.singletonList(type(ProcessStatus.SUCCESS)),
        historyStore.statusUpdates);
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.SUCCESS, ends.get(0).getProcessStatus());
    assertEquals(0, proxy.getRunningNodeCount());

    // 重复终态回调不能重复结束流水线
    proxy.statusChange(mergeRecord);
    assertEquals(1, ends.size());
  }

  @Test
  void prTerminateResultShouldCloseReviewNodeAndStopHistory() {
    try {
      new InternalEventFactory(Collections.<com.zj.master.dispatch.listener.IStopEventListener>singletonList(proxy));
    } catch (IllegalArgumentException ignored) {
      // 同一JVM内重复执行时监听器已注册
    }
    registerPipelineNode("n-review");
    registerPipelineNode("n-merge");
    List<String> messages = Collections.singletonList(
        "PR已被 bob 关闭（动作：关闭PR，时间：2026-01-01 00:00:00）");
    reviewResult = result(true, ProcessStatus.STOP.getType(), messages, true);

    PipelineTask task = task(
        prNode("n-review", ExecuteType.PR_REVIEW.name(), false),
        prNode("n-merge", ExecuteType.PR_MERGE.name(), false));
    proxy.runTask(task);

    NodeRecordBO reviewRecord = nodeStore.recordByNode("n-review");
    assertNotNull(reviewRecord);
    assertEquals(type(ProcessStatus.STOP), reviewRecord.getStatus());
    assertEquals(messages, reviewRecord.getResult());
    assertEquals(type(ProcessStatus.STOP), historyStore.history.getPipelineStatus());
    assertEquals(Collections.singletonList(type(ProcessStatus.STOP)), historyStore.statusUpdates);
    assertTrue(mergeRequests.isEmpty());
    assertFalse(proxy.isExitTask("h-1"));
    assertEquals(1, clientHandler.recordedCalls("stopTaskLoopQuery").size());
    assertEquals(1, nodeStore.updateRunningCalls.size());
    assertTrue(ends.isEmpty(), "PR终止不走成功/失败收尾");
    assertEquals(0, proxy.getRunningNodeCount());
  }

  @Test
  void prNodeConsoleUnavailableShouldFailNodeAndPipeline() {
    registerPipelineNode("n-review");
    registerPipelineNode("n-merge");
    reviewResult = null;
    PipelineTask task = task(
        prNode("n-review", ExecuteType.PR_REVIEW.name(), false),
        prNode("n-merge", ExecuteType.PR_MERGE.name(), false));

    proxy.runTask(task);

    NodeRecordBO reviewRecord = nodeStore.recordByNode("n-review");
    assertNotNull(reviewRecord);
    assertEquals(type(ProcessStatus.FAIL), reviewRecord.getStatus());
    assertEquals(Collections.singletonList("PR审核查询失败：无法连接Windy服务"),
        reviewRecord.getResult());
    assertEquals(type(ProcessStatus.FAIL), historyStore.history.getPipelineStatus());
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.FAIL, ends.get(0).getProcessStatus());
    assertTrue(mergeRequests.isEmpty());
    assertEquals(0, nodeStore.updateRunningCalls.size(), "节点失败不能批量改写其他节点状态");
    assertEquals(0, clientHandler.recordedCalls("stopTaskLoopQuery").size(),
        "节点失败不能通知client停止其他节点执行");
    assertEquals(0, proxy.getRunningNodeCount());
    assertEquals(0, proxy.getTaskSize());
  }

  @Test
  void prMergeFailedResultShouldFailPipeline() {
    registerPipelineNode("n-review");
    registerPipelineNode("n-merge");
    reviewResult = result(true, ProcessStatus.SUCCESS.getType(),
        Collections.singletonList("PR审核通过：已通过CR 1/1"), false);
    List<String> failMessages = Collections.singletonList(
        "PR尚未满足CR审核通过条件（已通过CR 0/1）");
    mergeResult = result(false, ProcessStatus.FAIL.getType(), failMessages, false);

    PipelineTask task = task(
        prNode("n-review", ExecuteType.PR_REVIEW.name(), false),
        prNode("n-merge", ExecuteType.PR_MERGE.name(), false));
    proxy.runTask(task);

    NodeRecordBO reviewRecord = nodeStore.recordByNode("n-review");
    NodeRecordBO mergeRecord = nodeStore.recordByNode("n-merge");
    assertNotNull(reviewRecord);
    assertNotNull(mergeRecord);
    assertEquals(type(ProcessStatus.SUCCESS), reviewRecord.getStatus());
    assertEquals(type(ProcessStatus.FAIL), mergeRecord.getStatus());
    assertEquals(failMessages, mergeRecord.getResult());
    assertEquals(type(ProcessStatus.FAIL), historyStore.history.getPipelineStatus());
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.FAIL, ends.get(0).getProcessStatus());
    assertEquals(0, proxy.getRunningNodeCount());
    assertFalse(proxy.isExitTask("h-1"));
  }

  private void registerPipelineNode(String nodeId) {
    PipelineNodeBO node = new PipelineNodeBO();
    node.setNodeId(nodeId);
    node.setPipelineId("p-1");
    pipelineNodes.add(node);
  }

  private TaskNode node(String nodeId, String executeType, boolean parallel) {
    TaskNode node = new TaskNode();
    node.setNodeId(nodeId);
    node.setHistoryId("h-1");
    node.setServiceId("svc-1");
    node.setBranch("feature/demo");
    node.setExecuteType(executeType);
    node.setParallel(parallel);
    return node;
  }

  private TaskNode prNode(String nodeId, String executeType, boolean parallel) {
    TaskNode node = node(nodeId, executeType, parallel);
    node.setPrId("pr-1");
    return node;
  }

  private PipelineTask task(TaskNode... nodes) {
    PipelineTask task = new PipelineTask();
    task.setHistoryId("h-1");
    task.setPipelineId("p-1");
    task.setLogId("log-1");
    task.addAll(Arrays.asList(nodes));
    return task;
  }

  private void completeNode(NodeRecordBO record, ProcessStatus status) {
    record.setStatus(status.getType());
    proxy.statusChange(record);
  }

  private PrNodeSyncResult result(boolean success, Integer status, List<String> messages,
      boolean terminate) {
    PrNodeSyncResult result = new PrNodeSyncResult();
    result.setSuccess(success);
    result.setStatus(status);
    result.setMessageList(messages);
    result.setTerminateHistory(terminate);
    return result;
  }

  private static Integer type(ProcessStatus status) {
    return status.getType();
  }

  private static Object objectMethod(Object proxy, Method method, Object[] args) {
    if ("toString".equals(method.getName())) {
      return "stub";
    }
    if ("hashCode".equals(method.getName())) {
      return System.identityHashCode(proxy);
    }
    if ("equals".equals(method.getName())) {
      return proxy == args[0];
    }
    return null;
  }

  private static class NodeStore implements InvocationHandler {

    private final Map<String, NodeRecordBO> byId = new LinkedHashMap<>();
    private final List<Object[]> updateRunningCalls = new ArrayList<>();

    NodeRecordBO ensureRecord(String historyId, String nodeId) {
      return byId.computeIfAbsent("r-" + nodeId, key -> {
        NodeRecordBO record = new NodeRecordBO();
        record.setRecordId(key);
        record.setNodeId(nodeId);
        record.setHistoryId(historyId);
        record.setStatus(ProcessStatus.RUNNING.getType());
        return record;
      });
    }

    NodeRecordBO recordByNode(String nodeId) {
      return byId.values().stream()
          .filter(record -> Objects.equals(nodeId, record.getNodeId()))
          .findFirst().orElse(null);
    }

    @Override
    @SuppressWarnings("unchecked")
    public Object invoke(Object proxy, Method method, Object[] args) {
      if (method.getDeclaringClass() == Object.class) {
        return objectMethod(proxy, method, args);
      }
      switch (method.getName()) {
        case "saveNodeRecord": {
          NodeRecordBO saved = (NodeRecordBO) args[0];
          byId.put(saved.getRecordId(), saved);
          return true;
        }
        case "updateNodeRecord": {
          NodeRecordBO update = (NodeRecordBO) args[0];
          NodeRecordBO exist = byId.get(update.getRecordId());
          if (Objects.nonNull(exist)) {
            if (Objects.nonNull(update.getStatus())) {
              exist.setStatus(update.getStatus());
            }
            if (Objects.nonNull(update.getResult())) {
              exist.setResult(update.getResult());
            }
          }
          return true;
        }
        case "updateNodeRecordStatus": {
          NodeRecordBO target = byId.get((String) args[0]);
          if (Objects.nonNull(target)) {
            target.setStatus((Integer) args[1]);
            target.setResult((List<String>) args[2]);
          }
          return true;
        }
        case "updateRunningNodeStatus": {
          updateRunningCalls.add(args);
          ProcessStatus stop = (ProcessStatus) args[1];
          for (NodeRecordBO record : byId.values()) {
            if (Objects.equals(record.getStatus(), ProcessStatus.RUNNING.getType())) {
              record.setStatus(stop.getType());
              record.setResult(new ArrayList<>(Collections.singletonList(stop.getDesc())));
            }
          }
          return null;
        }
        case "getRecordById":
          return byId.get((String) args[0]);
        case "getRecordsByHistoryId": {
          List<NodeRecordBO> list = new ArrayList<>();
          for (NodeRecordBO record : byId.values()) {
            if (Objects.equals(args[0], record.getHistoryId())) {
              list.add(record);
            }
          }
          return list;
        }
        default:
          return defaultValue(method.getReturnType());
      }
    }
  }

  private static class HistoryStore implements InvocationHandler {

    private final PipelineHistoryBO history = new PipelineHistoryBO();
    private final List<Integer> statusUpdates = new ArrayList<>();

    HistoryStore() {
      history.setHistoryId("h-1");
      history.setPipelineId("p-1");
      history.setPipelineStatus(ProcessStatus.RUNNING.getType());
      history.setExecutor("alice");
    }

    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
      if (method.getDeclaringClass() == Object.class) {
        return objectMethod(proxy, method, args);
      }
      switch (method.getName()) {
        case "getPipelineHistory":
          return Objects.equals("h-1", args[0]) ? history : null;
        case "updateStatus": {
          ProcessStatus status = (ProcessStatus) args[1];
          statusUpdates.add(status.getType());
          history.setPipelineStatus(status.getType());
          return true;
        }
        case "updateCurrentStage":
          return true;
        default:
          return defaultValue(method.getReturnType());
      }
    }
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
        return objectMethod(proxy, method, args);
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

  @SuppressWarnings("unchecked")
  private static <T> T stub(Class<T> type, InvocationHandler handler) {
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
}
