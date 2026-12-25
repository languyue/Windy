package com.zj.master.dispatch.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.repository.log.IDispatchLogCommandRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.master.dispatch.pipeline.listener.IPipelineEndListener;
import com.zj.master.entity.vo.NodeStatusChange;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class PipelineEndProcessorTest {

  private PipelineHistoryBO history;
  private List<NodeRecordBO> records;
  private List<Integer> historyStatusUpdates;
  private List<NodeStatusChange> ends;
  private StubHandler historyHandler;
  private StubHandler recordHandler;
  private StubHandler nodeHandler;
  private StubHandler dispatchLogHandler;
  private PipelineEndProcessor processor;

  @BeforeEach
  void setUp() {
    history = new PipelineHistoryBO();
    history.setHistoryId("h-1");
    history.setPipelineStatus(ProcessStatus.RUNNING.getType());
    records = new ArrayList<>();
    historyStatusUpdates = new ArrayList<>();
    ends = new ArrayList<>();
    historyHandler = new StubHandler()
        .on("getPipelineHistory", args -> history)
        .on("updateStatus", args -> {
          ProcessStatus status = (ProcessStatus) args[1];
          historyStatusUpdates.add(status.getType());
          history.setPipelineStatus(status.getType());
          return true;
        });
    recordHandler = new StubHandler().on("getRecordsByHistoryId", args -> records);
    nodeHandler = new StubHandler();
    dispatchLogHandler = new StubHandler().on("updateLogStatus", args -> true);
    processor = new PipelineEndProcessor(
        stub(IPipelineNodeQueryRepository.class, nodeHandler),
        stub(INodeRecordQueryRepository.class, recordHandler),
        stub(IDispatchLogCommandRepository.class, dispatchLogHandler),
        stub(IPipelineHistoryCommandRepository.class, historyHandler),
        Collections.<IPipelineEndListener>singletonList(change -> ends.add(change)));
  }

  @Test
  void ignoreNullChangeAndDoNotRewriteCompleteHistory() {
    processor.statusChange(null);
    processor.statusChange(change(null, ProcessStatus.SUCCESS));

    history.setPipelineStatus(ProcessStatus.SUCCESS.getType());
    processor.statusChange(change("n-1", ProcessStatus.FAIL));
    processor.statusChange(change("n-1", ProcessStatus.SUCCESS));

    assertTrue(historyStatusUpdates.isEmpty());
    assertTrue(ends.isEmpty());
    assertTrue(dispatchLogHandler.recordedCalls("updateLogStatus").isEmpty());
  }

  @Test
  void failStatusShouldUpdateHistoryAndNotifyListener() {
    processor.statusChange(change("n-1", ProcessStatus.FAIL));

    assertEquals(Collections.singletonList(type(ProcessStatus.FAIL)), historyStatusUpdates);
    assertEquals(type(ProcessStatus.FAIL), history.getPipelineStatus());
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.FAIL, ends.get(0).getProcessStatus());
    List<Object[]> logUpdates = dispatchLogHandler.recordedCalls("updateLogStatus");
    assertEquals(1, logUpdates.size());
    assertEquals("log-1", logUpdates.get(0)[0]);
    assertEquals(type(ProcessStatus.FAIL), logUpdates.get(0)[1]);
  }

  @Test
  void parallelSuccessMustNotMarkPipelineSuccessWhenAnotherNodeFailed() {
    registerPipelineNodes("n-1", "n-2", "n-3");
    record("n-1", ProcessStatus.SUCCESS.getType());
    record("n-2", ProcessStatus.FAIL.getType());
    record("n-3", ProcessStatus.SUCCESS.getType());

    processor.statusChange(change("n-3", ProcessStatus.SUCCESS));
    assertTrue(historyStatusUpdates.isEmpty(), "存在失败节点时并行成功回调不能把流水线置为成功");
    assertTrue(ends.isEmpty());

    // 忽略失败视为可推进的成功终态
    records.get(1).setStatus(ProcessStatus.IGNORE_FAIL.getType());
    processor.statusChange(change("n-1", ProcessStatus.SUCCESS));

    assertEquals(Collections.singletonList(type(ProcessStatus.SUCCESS)), historyStatusUpdates);
    assertEquals(1, ends.size());
    assertEquals(ProcessStatus.SUCCESS, ends.get(0).getProcessStatus());
    List<Object[]> logUpdates = dispatchLogHandler.recordedCalls("updateLogStatus");
    assertEquals(1, logUpdates.size());
    assertEquals("log-1", logUpdates.get(0)[0]);
    assertEquals(type(ProcessStatus.SUCCESS), logUpdates.get(0)[1]);
  }

  @Test
  void missingPipelineNodeShouldBeHandledSafely() {
    record("n-1", ProcessStatus.SUCCESS.getType());
    nodeHandler.on("getPipelineNode", args -> null);
    processor.statusChange(change("n-1", ProcessStatus.SUCCESS));
    assertTrue(historyStatusUpdates.isEmpty());

    processor.statusChange(change(null, ProcessStatus.SUCCESS));
    assertTrue(historyStatusUpdates.isEmpty());
  }

  @Test
  void nullRecordListShouldNotBreakEndProcessor() {
    registerPipelineNodes("n-1");
    recordHandler.on("getRecordsByHistoryId", args -> null);
    processor.statusChange(change("n-1", ProcessStatus.SUCCESS));
    assertTrue(historyStatusUpdates.isEmpty());
    assertTrue(ends.isEmpty());
  }

  @Test
  void nullPipelineNodesShouldNotThrow() {
    registerPipelineNodes("n-1");
    record("n-1", ProcessStatus.SUCCESS.getType());
    nodeHandler.on("getPipelineNodes", args -> null);
    processor.statusChange(change("n-1", ProcessStatus.SUCCESS));
    assertTrue(historyStatusUpdates.isEmpty());
  }

  private void registerPipelineNodes(String... nodeIds) {
    List<PipelineNodeBO> nodes = new ArrayList<>();
    for (String nodeId : nodeIds) {
      PipelineNodeBO node = new PipelineNodeBO();
      node.setNodeId(nodeId);
      node.setPipelineId("p-1");
      nodes.add(node);
    }
    nodeHandler.on("getPipelineNode", args -> nodes.stream()
        .filter(node -> Objects.equals(node.getNodeId(), args[0]))
        .findFirst().orElse(null));
    nodeHandler.on("getPipelineNodes", args -> nodes);
  }

  private NodeRecordBO record(String nodeId, Integer status) {
    NodeRecordBO bo = new NodeRecordBO();
    bo.setNodeId(nodeId);
    bo.setRecordId("r-" + nodeId);
    bo.setHistoryId("h-1");
    bo.setStatus(status);
    records.add(bo);
    return bo;
  }

  private NodeStatusChange change(String nodeId, ProcessStatus status) {
    return NodeStatusChange.builder().historyId("h-1").pipelineId("p-1").nodeId(nodeId)
        .processStatus(status).logId("log-1").build();
  }

  private static Integer type(ProcessStatus status) {
    return status.getType();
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
