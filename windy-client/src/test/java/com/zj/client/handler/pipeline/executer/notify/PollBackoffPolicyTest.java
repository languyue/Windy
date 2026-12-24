package com.zj.client.handler.pipeline.executer.notify;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 轮询退避策略回归：未配置退避的其他轮询默认指数退避，显式 fixed 与等待节点保持固定间隔
 */
public class PollBackoffPolicyTest {

  @Test
  void unconfiguredPollShouldBackoffExponentially() {
    TaskNode node = node(ExecuteType.BUILD.name(), null);
    assertEquals(5, PollBackoffPolicy.nextDelaySeconds(node, 0));
    assertEquals(10, PollBackoffPolicy.nextDelaySeconds(node, 1));
    assertEquals(20, PollBackoffPolicy.nextDelaySeconds(node, 2));
    assertEquals(40, PollBackoffPolicy.nextDelaySeconds(node, 3));
    assertEquals(80, PollBackoffPolicy.nextDelaySeconds(node, 4));
    assertEquals(160, PollBackoffPolicy.nextDelaySeconds(node, 5));
    // 5 * 2^6 = 320 封顶 300，之后保持 300 不再增长
    assertEquals(300, PollBackoffPolicy.nextDelaySeconds(node, 6));
    assertEquals(300, PollBackoffPolicy.nextDelaySeconds(node, 100));
  }

  @Test
  void explicitExponentialShouldUseConfiguredBaseInterval() {
    RefreshContext refreshContext = new RefreshContext();
    refreshContext.setPollIntervalSeconds(10);
    refreshContext.setPollBackoff(PollBackoffPolicy.BACKOFF_EXPONENTIAL);
    TaskNode node = node(ExecuteType.HTTP.name(), refreshContext);
    assertEquals(10, PollBackoffPolicy.nextDelaySeconds(node, 0));
    assertEquals(20, PollBackoffPolicy.nextDelaySeconds(node, 1));
    assertEquals(40, PollBackoffPolicy.nextDelaySeconds(node, 2));
  }

  @Test
  void exponentialBackoffShouldRespectMaxSeconds() {
    RefreshContext refreshContext = new RefreshContext();
    refreshContext.setPollIntervalSeconds(20);
    refreshContext.setPollBackoff(PollBackoffPolicy.BACKOFF_EXPONENTIAL);
    TaskNode node = node(ExecuteType.HTTP.name(), refreshContext);
    // 20 * 2^4 = 320 超过 300 上限，封顶为 300
    assertEquals(300, PollBackoffPolicy.nextDelaySeconds(node, 4));
  }

  @Test
  void explicitFixedShouldKeepConfiguredInterval() {
    RefreshContext refreshContext = new RefreshContext();
    refreshContext.setPollIntervalSeconds(3);
    refreshContext.setPollBackoff(PollBackoffPolicy.BACKOFF_FIXED);
    TaskNode node = node(ExecuteType.HTTP.name(), refreshContext);
    assertEquals(3, PollBackoffPolicy.nextDelaySeconds(node, 0));
    assertEquals(3, PollBackoffPolicy.nextDelaySeconds(node, 10));
  }

  @Test
  void waitNodeShouldAlwaysKeepFixedInterval() {
    RefreshContext refreshContext = new RefreshContext();
    refreshContext.setPollBackoff(PollBackoffPolicy.BACKOFF_EXPONENTIAL);
    TaskNode node = node(ExecuteType.WAIT.name(), refreshContext);
    assertEquals(5, PollBackoffPolicy.nextDelaySeconds(node, 0));
    assertEquals(5, PollBackoffPolicy.nextDelaySeconds(node, 10));
  }

  @Test
  void invalidIntervalShouldFallbackToDefault() {
    RefreshContext refreshContext = new RefreshContext();
    refreshContext.setPollIntervalSeconds(0);
    refreshContext.setPollBackoff(PollBackoffPolicy.BACKOFF_FIXED);
    TaskNode node = node(ExecuteType.HTTP.name(), refreshContext);
    assertEquals(5, PollBackoffPolicy.nextDelaySeconds(node, 0));
  }

  private TaskNode node(String executeType, RefreshContext refreshContext) {
    TaskNode node = new TaskNode();
    node.setExecuteType(executeType);
    node.setRefreshContext(refreshContext);
    return node;
  }
}
