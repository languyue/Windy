package com.zj.pipeline.adapter;

import com.zj.common.utils.OrikaUtil;
import com.zj.contract.interaction.metric.IMetricPipelineReader;
import com.zj.contract.interaction.metric.NodeFailureView;
import com.zj.contract.interaction.metric.PipelineRunView;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 流水线执行数据只读查询端口的实现。
 *
 * <p>流水线域读取自己的历史与节点记录，收敛成效能指标统计所需的最小视图。</p>
 *
 * @author guyuelan
 */
@Service
public class MetricPipelineReader implements IMetricPipelineReader {

  private static final int MAX_FAILURE_NODES = 8;

  private final IPipelineHistoryQueryRepository pipelineHistoryRepository;
  private final INodeRecordQueryRepository nodeRecordRepository;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;

  public MetricPipelineReader(IPipelineHistoryQueryRepository pipelineHistoryRepository,
      INodeRecordQueryRepository nodeRecordRepository,
      IPipelineNodeQueryRepository pipelineNodeRepository) {
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.nodeRecordRepository = nodeRecordRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
  }

  @Override
  public List<PipelineRunView> listPipelineRuns(long startTime, long endTime) {
    List<PipelineHistoryBO> histories = pipelineHistoryRepository.listHistoriesBetween(startTime,
        endTime);
    if (Objects.isNull(histories) || histories.isEmpty()) {
      return Collections.emptyList();
    }
    return OrikaUtil.convertList(histories, PipelineRunView.class);
  }

  @Override
  public List<NodeFailureView> countFailedNodes(long startTime, long endTime) {
    List<NodeRecordBO> records = nodeRecordRepository.listNodeRecordsBetween(startTime, endTime);
    if (Objects.isNull(records) || records.isEmpty()) {
      return Collections.emptyList();
    }
    Map<String, String> nodeNameCache = new HashMap<>();
    Map<String, Integer> failureCount = new HashMap<>();
    for (NodeRecordBO record : records) {
      ProcessStatus status = ProcessStatus.exchange(record.getStatus());
      if (Objects.isNull(status) || !status.isFailStatus()) {
        continue;
      }
      String nodeName = resolveNodeName(record.getNodeId(), nodeNameCache);
      failureCount.merge(nodeName, 1, Integer::sum);
    }
    List<NodeFailureView> failureViews = new ArrayList<>();
    failureCount.forEach((nodeName, count) -> {
      NodeFailureView view = new NodeFailureView();
      view.setNodeName(nodeName);
      view.setCount(count);
      failureViews.add(view);
    });
    return failureViews.stream()
        .sorted(Comparator.comparing(NodeFailureView::getCount).reversed()
            .thenComparing(NodeFailureView::getNodeName))
        .limit(MAX_FAILURE_NODES)
        .collect(Collectors.toList());
  }

  private String resolveNodeName(String nodeId, Map<String, String> nodeNameCache) {
    if (StringUtils.isBlank(nodeId)) {
      return "未知节点";
    }
    if (nodeNameCache.containsKey(nodeId)) {
      return nodeNameCache.get(nodeId);
    }
    PipelineNodeBO node = pipelineNodeRepository.getPipelineNode(nodeId);
    String nodeName = Objects.isNull(node) || StringUtils.isBlank(node.getNodeName())
        ? nodeId : node.getNodeName();
    nodeNameCache.put(nodeId, nodeName);
    return nodeName;
  }
}
