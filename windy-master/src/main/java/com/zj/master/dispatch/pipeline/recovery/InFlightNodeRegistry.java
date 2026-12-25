package com.zj.master.dispatch.pipeline.recovery;

import com.zj.contract.model.pipeline.node.TaskNode;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * master 在途节点注册表（仅内存）。
 *
 * <p>扫描线程只读快照，不做任何数据库查询；epoch 校验用于丢弃失联恢复前的旧记录通知。</p>
 */
@Slf4j
@Component
public class InFlightNodeRegistry {

    private final Map<String, InFlightNode> nodes = new ConcurrentHashMap<>();

    public void register(TaskNode taskNode, String clientIp, String clientAddress, String recordId,
                         boolean queryOnly) {
        if (Objects.isNull(taskNode) || StringUtils.isBlank(taskNode.getHistoryId())
                || StringUtils.isBlank(taskNode.getNodeId())) {
            return;
        }
        long now = System.currentTimeMillis();
        InFlightNode node = new InFlightNode(taskNode, clientIp, clientAddress, recordId, now);
        node.setQueryOnly(queryOnly);
        nodes.put(node.key(), node);
    }

    public InFlightNode get(String historyId, String nodeId) {
        if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId)) {
            return null;
        }
        return nodes.get(InFlightNode.keyOf(historyId, nodeId));
    }

    public void remove(String historyId, String nodeId) {
        if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId)) {
            return;
        }
        nodes.remove(InFlightNode.keyOf(historyId, nodeId));
    }

    /**
     * 移除并返回节点，用于终态通知到达时结束失联恢复跟踪
     */
    public InFlightNode complete(String historyId, String nodeId) {
        if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId)) {
            return null;
        }
        return nodes.remove(InFlightNode.keyOf(historyId, nodeId));
    }

    public void removeByHistory(String historyId) {
        if (StringUtils.isBlank(historyId)) {
            return;
        }
        String prefix = historyId + "#";
        nodes.keySet().removeIf(key -> key.startsWith(prefix));
    }

    public List<InFlightNode> snapshot() {
        return new ArrayList<>(nodes.values());
    }

    public int size() {
        return nodes.size();
    }

    /**
     * 处于失联状态（窗口内或恢复等待中）的节点数
     */
    public int getLostPendingCount() {
        int count = 0;
        for (InFlightNode node : nodes.values()) {
            if (node.getState() != InFlightNode.LostState.NONE) {
                count++;
            }
        }
        return count;
    }

    /**
     * 通知的 recordId 是否与节点当前 epoch 不一致（失联重发后旧记录迟到的通知）
     */
    public boolean isStaleEpoch(String historyId, String nodeId, String recordId) {
        if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId) || StringUtils.isBlank(recordId)) {
            return false;
        }
        InFlightNode node = nodes.get(InFlightNode.keyOf(historyId, nodeId));
        if (Objects.isNull(node)) {
            return false;
        }
        String expected = node.getRecordId();
        return StringUtils.isNotBlank(expected) && !Objects.equals(expected, recordId);
    }

    /**
     * 首次非终态通知把 client 生成的 recordId 绑定为当前 epoch
     */
    public boolean bindRecordId(String historyId, String nodeId, String recordId) {
        if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId) || StringUtils.isBlank(recordId)) {
            return false;
        }
        InFlightNode node = nodes.get(InFlightNode.keyOf(historyId, nodeId));
        if (Objects.isNull(node)) {
            return false;
        }
        return node.bindRecordId(recordId);
    }
}
