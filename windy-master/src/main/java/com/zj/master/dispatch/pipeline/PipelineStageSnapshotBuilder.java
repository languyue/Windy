package com.zj.master.dispatch.pipeline;

import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageSnapshot;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineStageQueryRepository;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 生成流水线执行时的阶段拓扑快照，随执行历史落库。
 *
 * <p>历史进度与阶段流程按执行当时的结构聚合，流水线后续增删阶段或节点
 * 不会改写已有历史的展示。</p>
 *
 * @author guyuelan
 */
@Component
public class PipelineStageSnapshotBuilder {

  private final IPipelineStageQueryRepository pipelineStageRepository;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;

  public PipelineStageSnapshotBuilder(IPipelineStageQueryRepository pipelineStageRepository,
      IPipelineNodeQueryRepository pipelineNodeRepository) {
    this.pipelineStageRepository = pipelineStageRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
  }

  /**
   * 按流水线当前编排生成阶段快照，阶段顺序与节点顺序与执行下发顺序一致
   */
  public List<PipelineStageSnapshot> build(String pipelineId) {
    if (StringUtils.isBlank(pipelineId)) {
      return Collections.emptyList();
    }
    List<PipelineStageBO> stages = pipelineStageRepository.sortPipelineNodes(pipelineId);
    if (Objects.isNull(stages) || stages.isEmpty()) {
      return Collections.emptyList();
    }
    Map<String, List<PipelineNodeBO>> stageNodeMap = pipelineNodeRepository.getPipelineNodes(pipelineId)
        .stream().filter(node -> Objects.nonNull(node.getStageId()))
        .collect(Collectors.groupingBy(PipelineNodeBO::getStageId));
    return stages.stream().map(stage -> {
      PipelineStageSnapshot snapshot = new PipelineStageSnapshot();
      snapshot.setStageId(stage.getStageId());
      snapshot.setStageName(stage.getStageName());
      snapshot.setType(stage.getType());
      snapshot.setSortOrder(stage.getSortOrder());
      snapshot.setNodes(stageNodeMap.getOrDefault(stage.getStageId(), Collections.emptyList())
          .stream()
          .sorted(Comparator.comparing(PipelineNodeBO::getSortOrder,
              Comparator.nullsLast(Integer::compareTo)))
          .map(PipelineStageSnapshotBuilder::buildNodeSnapshot)
          .collect(Collectors.toList()));
      return snapshot;
    }).collect(Collectors.toList());
  }

  private static PipelineStageSnapshot.NodeSnapshot buildNodeSnapshot(PipelineNodeBO node) {
    PipelineStageSnapshot.NodeSnapshot snapshot = new PipelineStageSnapshot.NodeSnapshot();
    snapshot.setNodeId(node.getNodeId());
    snapshot.setNodeName(node.getNodeName());
    snapshot.setActionId(Optional.ofNullable(node.getConfigDetail())
        .map(configDetail -> configDetail.getActionId()).orElse(null));
    snapshot.setParallel(node.getParallel());
    return snapshot;
  }
}
