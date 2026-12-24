package com.zj.master.dispatch.pipeline.recovery;

import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.rpc.IClientInvoker;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 失联检测与恢复状态机回归：
 * 恢复窗口内保持 RUNNING、窗口到期只处置一次、重发等待期仍可超时收尾、注册表为空不误判。
 *
 * @author guyuelan
 */
public class ClientLostRecoveryFlowTest {

  @Test
  void inFlightNodeShouldOnlyAllowSingleRecoveryAndSingleTimeout() {
    InFlightNode node = new InFlightNode(taskNode("h", "n", "APPROVAL"), "10.0.0.1",
        "10.0.0.1:8080", "r1", 1000L);

    assertTrue(node.markLost(60000L));
    assertFalse(node.markLost(70000L), "失联标记只允许第一次进入恢复窗口");
    assertTrue(node.claimRecovery());
    assertFalse(node.claimRecovery(), "恢复处置只允许执行一次");

    node.prepareRedispatch("r2", "10.0.0.2", "10.0.0.2:8080", false);
    assertTrue(node.claimTimeout(), "重发等待期仍可超时收尾");
    assertFalse(node.claimTimeout(), "超时收尾只允许执行一次");
  }

  @Test
  void scannerShouldSkipWhenAliveClientSetIsEmpty() {
    InFlightNodeRegistry registry = new InFlightNodeRegistry();
    registry.register(taskNode("h1", "n1", "HTTP"), "10.0.0.1", "10.0.0.1:8080", "r1", false);
    RecordingHandler handler = new RecordingHandler();
    ClientLostScanner scanner = new ClientLostScanner(registry,
        directory(Collections.emptyList()), handler, invoker(false), 15000, 120);

    scanner.scan();

    assertEquals(InFlightNode.LostState.NONE, registry.get("h1", "n1").getState(),
        "存活集合为空时不能判定失联");
    assertTrue(handler.expired.isEmpty());
  }

  @Test
  void scannerShouldKeepRunningDuringWindowThenRecoverOnce() {
    InFlightNodeRegistry registry = new InFlightNodeRegistry();
    registry.register(taskNode("h2", "n2", "HTTP"), "10.0.0.1", "10.0.0.1:8080", "r2", false);
    RecordingHandler handler = new RecordingHandler();
    //窗口为 0 秒：第一轮只标记失联，下一轮才到期处置
    ClientLostScanner scanner = new ClientLostScanner(registry,
        directory(Collections.singletonList("10.0.0.9")), handler, invoker(false), 15000, 0);

    scanner.scan();
    InFlightNode node = registry.get("h2", "n2");
    assertEquals(InFlightNode.LostState.LOST_WAITING, node.getState());
    assertEquals(1, registry.getLostPendingCount());
    assertTrue(handler.expired.isEmpty(), "窗口内不处置");

    scanner.scan();
    assertEquals(1, handler.expired.size(), "窗口到期只处置一次");
    scanner.scan();
    assertEquals(1, handler.expired.size(), "恢复处置后不重复触发");
  }

  @Test
  void scannerShouldNotMarkLostWhenPingReachable() {
    InFlightNodeRegistry registry = new InFlightNodeRegistry();
    registry.register(taskNode("h3", "n3", "HTTP"), "10.0.0.1", "10.0.0.1:8080", "r3", false);
    RecordingHandler handler = new RecordingHandler();
    ClientLostScanner scanner = new ClientLostScanner(registry,
        directory(Collections.singletonList("10.0.0.9")), handler, invoker(true), 15000, 120);

    scanner.scan();

    assertEquals(InFlightNode.LostState.NONE, registry.get("h3", "n3").getState(),
        "探活可达时注册表可能滞后，不判定失联");
  }

  @Test
  void scannerShouldFinalizeTimeoutOnlyOnce() {
    InFlightNodeRegistry registry = new InFlightNodeRegistry();
    registry.register(taskNode("h4", "n4", "BUILD"), "10.0.0.1", "10.0.0.1:8080", "r4", false);
    RecordingHandler handler = new RecordingHandler();
    handler.timedOut = true;
    ClientLostScanner scanner = new ClientLostScanner(registry,
        directory(Collections.singletonList("10.0.0.9")), handler, invoker(false), 15000, 120);

    scanner.scan();
    scanner.scan();
    scanner.scan();

    assertEquals(1, handler.timeouts.size(), "超时收尾只执行一次");
  }

  @Test
  void registryShouldDropStaleEpochNotifyAndCleanByHistory() {
    InFlightNodeRegistry registry = new InFlightNodeRegistry();
    registry.register(taskNode("h5", "n5", "APPROVAL"), "10.0.0.1", "10.0.0.1:8080", null, false);

    assertTrue(registry.bindRecordId("h5", "n5", "r-old"), "首次通知绑定当前 epoch");
    assertFalse(registry.bindRecordId("h5", "n5", "r-other"), "已绑定 epoch 不被覆盖");
    assertFalse(registry.isStaleEpoch("h5", "n5", "r-old"));
    assertTrue(registry.isStaleEpoch("h5", "n5", "r-other"));

    InFlightNode node = registry.get("h5", "n5");
    node.markLost(60000L);
    node.prepareRedispatch("r-new", "10.0.0.2", "10.0.0.2:8080", false);
    assertTrue(registry.isStaleEpoch("h5", "n5", "r-old"), "重发后旧 epoch 通知必须丢弃");
    assertFalse(registry.isStaleEpoch("h5", "n5", "r-new"));

    registry.removeByHistory("h5");
    assertEquals(0, registry.size());
  }

  private static TaskNode taskNode(String historyId, String nodeId, String executeType) {
    TaskNode node = new TaskNode();
    node.setHistoryId(historyId);
    node.setNodeId(nodeId);
    node.setExecuteType(executeType);
    node.setLogId("log-1");
    node.setExecuteTime(System.currentTimeMillis());
    return node;
  }

  private static ClientInstanceDirectory directory(List<String> aliveIps) {
    return new ClientInstanceDirectory(null) {
      @Override
      public List<String> getAliveIps() {
        return aliveIps;
      }
    };
  }

  private static IClientInvoker invoker(boolean pingResult) {
    return (IClientInvoker) Proxy.newProxyInstance(IClientInvoker.class.getClassLoader(),
        new Class<?>[]{IClientInvoker.class}, (proxy, method, args) -> {
          if ("pingClient".equals(method.getName())) {
            return pingResult;
          }
          if (method.getReturnType() == boolean.class) {
            return false;
          }
          return null;
        });
  }

  private static class RecordingHandler implements IClientLostRecoveryHandler {

    private final List<InFlightNode> expired = new ArrayList<>();
    private final List<InFlightNode> timeouts = new ArrayList<>();
    private boolean timedOut;

    @Override
    public boolean isTimedOut(InFlightNode node, long now) {
      return timedOut;
    }

    @Override
    public void handleTimeout(InFlightNode node) {
      timeouts.add(node);
    }

    @Override
    public void handleExpired(InFlightNode node) {
      expired.add(node);
    }
  }
}
