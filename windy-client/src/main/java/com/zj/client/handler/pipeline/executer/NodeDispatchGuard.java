package com.zj.client.handler.pipeline.executer;

import com.zj.contract.model.pipeline.node.TaskNode;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 节点投递去重。
 *
 * <p>同一节点被重复投递（master 超时重投、网络重发、人工触发与调度撞车）时，只要前一次
 * 还没到终态，后一次直接丢弃。部署、合并这类节点重复执行的代价是真实的远端副作用，
 * 不能指望下游自己幂等。</p>
 *
 * <p>去重窗口覆盖"触发到终态"整段，而不是触发方法返回就放开：节点大多是触发后转轮询，
 * 触发返回时远端动作才刚刚开始，此时放开等于没去重。释放点在终态事件里，
 * 失败后的重试则必须能重新执行，否则一次失败会让该节点在本条流水线历史里永久跳过。</p>
 *
 * <p>key 用 historyId + nodeId 而不是 recordId：recordId 由 client 在触发时重新生成
 * （见 NodeExecutor.runNodeTask），每次投递都不一样，做不了去重标识。</p>
 *
 * @author guyuelan
 * @since 2023/7/4
 */
@Slf4j
@Component
public class NodeDispatchGuard {

  /**
   * 兜底过期时间。正常释放点是节点终态事件，这里只防"终态事件丢失导致标识永久残留"：
   * 节点卡住不报终态时，超时后允许重新投递，宁可重复执行也不能让节点永久卡死
   */
  private static final long EXPIRE_MILLIS = 30 * 60 * 1000L;

  private final Map<String, Long> inFlightNodes = new ConcurrentHashMap<>();

  /**
   * @return true 表示拿到执行权；false 表示同一节点还在执行中，本次投递应当直接丢弃
   */
  public boolean tryAcquire(TaskNode taskNode) {
    String nodeKey = buildNodeKey(taskNode);
    if (Objects.isNull(nodeKey)) {
      //标识缺失时不做去重：缺字段的节点会全部落到同一个 key 上，互相把对方挤掉
      return true;
    }
    long now = System.currentTimeMillis();
    Long expireAt = inFlightNodes.putIfAbsent(nodeKey, now + EXPIRE_MILLIS);
    if (Objects.isNull(expireAt)) {
      return true;
    }
    if (expireAt > now) {
      log.info("node is in flight, skip dispatch nodeKey={} recordId={}", nodeKey,
          taskNode.getRecordId());
      return false;
    }
    inFlightNodes.put(nodeKey, now + EXPIRE_MILLIS);
    log.info("stale dispatch mark replaced nodeKey={} recordId={}", nodeKey, taskNode.getRecordId());
    return true;
  }

  public void release(TaskNode taskNode) {
    String nodeKey = buildNodeKey(taskNode);
    if (Objects.nonNull(nodeKey)) {
      inFlightNodes.remove(nodeKey);
    }
  }

  private String buildNodeKey(TaskNode taskNode) {
    if (Objects.isNull(taskNode)) {
      return null;
    }
    String historyId = taskNode.getHistoryId();
    String nodeId = taskNode.getNodeId();
    if (Objects.nonNull(historyId) && Objects.nonNull(nodeId)) {
      return historyId + ":" + nodeId;
    }
    return taskNode.getRecordId();
  }
}
