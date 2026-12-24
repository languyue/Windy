package com.zj.client.handler.pipeline.executer.notify;

import com.zj.common.enums.ExecuteType;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;

import java.util.Objects;
import java.util.Optional;

/**
 * 节点轮询间隔策略。
 *
 * <p>显式配置 fixed 的 action 轮询与等待节点保持固定间隔；显式配置 exponential 或未配置
 * 退避策略的轮询（构建、部署、审批、用例等旧节点）在一直未到终态时统一按指数退避拉长间隔，
 * 避免固定周期空转。等待节点依赖本地计时器且与超时边界绑定，退避会拉长完成感知，必须固定间隔。</p>
 *
 * @author guyuelan
 * @since 2026/12/23
 */
final class PollBackoffPolicy {

  static final String BACKOFF_FIXED = "fixed";
  static final String BACKOFF_EXPONENTIAL = "exponential";
  private static final int MAX_BACKOFF_EXPONENT = 5;
  private static final long MAX_BACKOFF_SECONDS = 300;

  private PollBackoffPolicy() {
  }

  /**
   * 计算下一次查询的延迟秒数
   *
   * @param attempts 已完成的轮询次数，首次调度传 0
   */
  static long nextDelaySeconds(TaskNode node, int attempts) {
    RefreshContext refreshContext = node.getRefreshContext();
    int baseInterval = Optional.ofNullable(refreshContext)
        .map(RefreshContext::getPollIntervalSeconds)
        .filter(interval -> interval > 0)
        .orElse(NodeStatusQueryLooper.QUERY_INTERVAL_SECONDS);
    if (isFixedInterval(node, refreshContext)) {
      return baseInterval;
    }
    int exponent = Math.min(Math.max(attempts, 0), MAX_BACKOFF_EXPONENT);
    return Math.min(baseInterval * (1L << exponent), MAX_BACKOFF_SECONDS);
  }

  private static boolean isFixedInterval(TaskNode node, RefreshContext refreshContext) {
    if (ExecuteType.WAIT.name().equalsIgnoreCase(node.getExecuteType())) {
      return true;
    }
    String backoff = Objects.isNull(refreshContext) ? null : refreshContext.getPollBackoff();
    return BACKOFF_FIXED.equalsIgnoreCase(backoff);
  }
}
