package com.zj.pipeline.service;

import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.NodeStatus;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineExecuteInfo;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageSnapshot;
import com.zj.domain.entity.bo.pipeline.PipelineStageStatus;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineStageQueryRepository;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2021/10/15
 */
@Slf4j
@Service
public class PipelineHistoryService {
  private final NodeRecordService recordService;
  private final IPipelineQueryRepository pipelineRepository;
  private final IPipelineHistoryQueryRepository pipelineHistoryRepository;
  private final IPipelineStageQueryRepository pipelineStageRepository;
  private final IPipelineNodeQueryRepository pipelineNodeRepository;
  private final IMasterCommand masterCommand;
  private final IUserQueryRepository userRepository;

  public PipelineHistoryService(NodeRecordService recordService,
                                IPipelineQueryRepository pipelineRepository,
                                IPipelineHistoryQueryRepository pipelineHistoryRepository,
                                IPipelineStageQueryRepository pipelineStageRepository,
                                IPipelineNodeQueryRepository pipelineNodeRepository,
                                IMasterCommand masterCommand,
                                IUserQueryRepository userRepository) {
    this.recordService = recordService;
    this.pipelineRepository = pipelineRepository;
    this.pipelineHistoryRepository = pipelineHistoryRepository;
    this.pipelineStageRepository = pipelineStageRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.masterCommand = masterCommand;
    this.userRepository = userRepository;
  }

  public PipelineHistoryBO getPipelineHistory(String historyId) {
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    if (Objects.nonNull(history)) {
      fillExecutorNames(Collections.singletonList(history));
    }
    return history;
  }

  /**
   * pipeline_history 的写权在 master，console 只下发命令
   */
  public String createPipelineHistory(PipelineHistoryBO pipelineHistoryBO) {
    PipelineHistoryCommand command = new PipelineHistoryCommand();
    command.setPipelineId(pipelineHistoryBO.getPipelineId());
    command.setServiceId(pipelineHistoryBO.getServiceId());
    // 归属与阶段以流水线当前配置为准，调用方传入只做兜底
    PipelineBO pipeline = pipelineRepository.getPipeline(pipelineHistoryBO.getPipelineId());
    command.setScope(Objects.nonNull(pipeline) && StringUtils.isNotBlank(pipeline.getScope())
        ? pipeline.getScope() : pipelineHistoryBO.getScope());
    command.setStage(Objects.nonNull(pipeline) && StringUtils.isNotBlank(pipeline.getStage())
        ? pipeline.getStage() : pipelineHistoryBO.getStage());
    command.setPipelineName(pipelineHistoryBO.getPipelineName());
    command.setBranch(pipelineHistoryBO.getBranch());
    command.setPipelineConfig(pipelineHistoryBO.getPipelineConfig());
    command.setPipelineStatus(pipelineHistoryBO.getPipelineStatus());
    String historyId = masterCommand.createPipelineHistory(command);
    return Objects.isNull(historyId) ? "" : historyId;
  }

  public List<PipelineHistoryBO> listPipelineHistories(String pipelineId) {
    checkPipeline(pipelineId);
    List<PipelineHistoryBO> histories = pipelineHistoryRepository.listPipelineHistories(pipelineId);
    fillExecutorNames(histories);
    return histories;
  }

  /**
   * 分页查询执行历史，并补充阶段名称与阶段完成进度
   */
  public PageSize<PipelineHistoryBO> listPipelineHistories(String pipelineId, String serviceId,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size) {
    PipelineBO pipeline = checkPipeline(pipelineId);
    String filterServiceId = PipelineService.isSystemPipeline(pipeline) ? serviceId : null;
    PageSize<PipelineHistoryBO> historyPage = pipelineHistoryRepository.listPipelineHistories(
        pipelineId, filterServiceId, branch, pipelineStatus, artifactVersion, page, size);
    fillStageSummary(historyPage.getData());
    return historyPage;
  }

  /**
   * 按服务 + 阶段查询执行历史，跨该服务该阶段下的全部流水线
   */
  public PageSize<PipelineHistoryBO> listServiceStageHistories(String serviceId, String stage,
      String branch, Integer pipelineStatus, String artifactVersion, int page, int size) {
    if (StringUtils.isBlank(serviceId)) {
      throw new ApiException(ErrorCode.NOT_FOUND_SERVICE);
    }
    PageSize<PipelineHistoryBO> historyPage = pipelineHistoryRepository
        .listHistoriesByServiceStage(serviceId, stage, branch, pipelineStatus, artifactVersion,
            page, size);
    fillStageSummary(historyPage.getData());
    return historyPage;
  }

  private void fillStageSummary(List<PipelineHistoryBO> histories) {
    if (CollectionUtils.isEmpty(histories)) {
      return;
    }
    fillExecutorNames(histories);
    List<String> historyIds = histories.stream().map(PipelineHistoryBO::getHistoryId)
        .filter(StringUtils::isNotBlank).collect(Collectors.toList());
    Map<String, List<NodeRecordBO>> historyRecords = recordService
        .getRecordSummariesByHistories(historyIds).stream()
        .filter(record -> StringUtils.isNotBlank(record.getHistoryId()))
        .collect(Collectors.groupingBy(NodeRecordBO::getHistoryId));
    Map<String, PipelineStageMeta> metaCache = new HashMap<>();
    histories.forEach(history -> {
      List<NodeRecordBO> records = historyRecords.getOrDefault(history.getHistoryId(),
          Collections.emptyList());
      Map<String, Integer> nodeStatusMap = records.stream()
          .filter(record -> Objects.nonNull(record.getNodeId()))
          .collect(Collectors.toMap(NodeRecordBO::getNodeId, NodeRecordBO::getStatus,
              (oldValue, newValue) -> newValue));
      if (CollectionUtils.isNotEmpty(history.getStageSnapshots())) {
        fillStageSummaryBySnapshot(history, nodeStatusMap);
        return;
      }
      fillStageSummaryByTopology(history, records, nodeStatusMap, metaCache);
    });
  }

  /**
   * 执行人落库的是用户ID，列表展示按昵称优先规则回填展示名
   */
  private void fillExecutorNames(List<PipelineHistoryBO> histories) {
    if (CollectionUtils.isEmpty(histories)) {
      return;
    }
    List<String> executorIds = histories.stream().map(PipelineHistoryBO::getExecutor)
        .filter(StringUtils::isNotBlank).distinct().collect(Collectors.toList());
    if (executorIds.isEmpty()) {
      return;
    }
    Map<String, String> nameMap = userRepository.getUserByUserList(executorIds).stream()
        .filter(user -> StringUtils.isNotBlank(user.getUserId()))
        .collect(Collectors.toMap(UserBO::getUserId, this::displayName,
            (oldValue, newValue) -> newValue));
    histories.forEach(history -> {
      if (StringUtils.isNotBlank(history.getExecutor())) {
        history.setExecutorName(nameMap.getOrDefault(history.getExecutor(), history.getExecutor()));
      }
    });
  }

  private String displayName(UserBO user) {
    if (StringUtils.isNotBlank(user.getNickName())) {
      return user.getNickName();
    }
    if (StringUtils.isNotBlank(user.getUserName())) {
      return user.getUserName();
    }
    return user.getUserId();
  }

  /**
   * 按执行时的阶段快照聚合进度：阶段总数取当时的阶段数，阶段完成要求快照内节点全部成功
   */
  private void fillStageSummaryBySnapshot(PipelineHistoryBO history,
      Map<String, Integer> nodeStatusMap) {
    List<PipelineStageSnapshot> stages = history.getStageSnapshots();
    history.setStageTotal(stages.size());
    int stageDone = 0;
    for (PipelineStageSnapshot stage : stages) {
      List<PipelineStageSnapshot.NodeSnapshot> nodes = Optional.ofNullable(stage.getNodes())
          .orElse(Collections.emptyList());
      boolean allSuccess = !nodes.isEmpty() && nodes.stream()
          .allMatch(node -> isSuccessStatus(nodeStatusMap.get(node.getNodeId())));
      if (allSuccess) {
        stageDone++;
      }
    }
    history.setStageDone(stageDone);
    String currentStageId = resolveSnapshotCurrentStage(history, stages, nodeStatusMap);
    history.setCurrentStageId(currentStageId);
    history.setCurrentStageName(stages.stream()
        .filter(stage -> Objects.equals(stage.getStageId(), currentStageId))
        .map(PipelineStageSnapshot::getStageName).findFirst().orElse(null));
  }

  /**
   * current_stage_id 在快照内时以落库为准，缺失或已不在快照时回退为快照中第一个未完成的阶段
   */
  private String resolveSnapshotCurrentStage(PipelineHistoryBO history,
      List<PipelineStageSnapshot> stages, Map<String, Integer> nodeStatusMap) {
    String currentStageId = history.getCurrentStageId();
    boolean inSnapshot = StringUtils.isNotBlank(currentStageId) && stages.stream()
        .anyMatch(stage -> Objects.equals(stage.getStageId(), currentStageId));
    if (inSnapshot) {
      return currentStageId;
    }
    return stages.stream().filter(stage -> {
      List<PipelineStageSnapshot.NodeSnapshot> nodes = Optional.ofNullable(stage.getNodes())
          .orElse(Collections.emptyList());
      return nodes.stream()
          .anyMatch(node -> !isSuccessStatus(nodeStatusMap.get(node.getNodeId())));
    }).map(PipelineStageSnapshot::getStageId).findFirst().orElse(null);
  }

  /**
   * 没有阶段快照的老历史按当前流水线编排回退计算
   */
  private void fillStageSummaryByTopology(PipelineHistoryBO history, List<NodeRecordBO> records,
      Map<String, Integer> nodeStatusMap, Map<String, PipelineStageMeta> metaCache) {
    PipelineStageMeta meta = getStageMeta(metaCache, history.getPipelineId());
    history.setStageTotal(meta.stages.size());
    String currentStageId = resolveCurrentStage(history, records, meta.nodeStageMap);
    history.setCurrentStageId(currentStageId);
    history.setCurrentStageName(meta.stageNameMap.get(currentStageId));
    int stageDone = 0;
    for (PipelineStageBO stage : meta.stages) {
      List<String> nodeIds = meta.stageNodeMap.getOrDefault(stage.getStageId(),
          Collections.emptyList());
      boolean allSuccess = !nodeIds.isEmpty() && nodeIds.stream()
          .allMatch(nodeId -> isSuccessStatus(nodeStatusMap.get(nodeId)));
      if (allSuccess) {
        stageDone++;
      }
    }
    history.setStageDone(stageDone);
  }

  /**
   * 跨流水线查询时每条历史按自己的 pipelineId 取阶段拓扑，按流水线缓存避免重复查询
   */
  private PipelineStageMeta getStageMeta(Map<String, PipelineStageMeta> cache, String pipelineId) {
    if (StringUtils.isBlank(pipelineId)) {
      return new PipelineStageMeta();
    }
    PipelineStageMeta exist = cache.get(pipelineId);
    if (Objects.nonNull(exist)) {
      return exist;
    }
    PipelineStageMeta meta = new PipelineStageMeta();
    meta.stages = pipelineStageRepository.sortPipelineNodes(pipelineId);
    meta.stageNameMap = meta.stages.stream()
        .collect(Collectors.toMap(PipelineStageBO::getStageId, PipelineStageBO::getStageName,
            (oldValue, newValue) -> newValue));
    pipelineNodeRepository.getPipelineNodes(pipelineId).forEach(node -> {
      meta.nodeStageMap.put(node.getNodeId(), node.getStageId());
      meta.stageNodeMap.computeIfAbsent(node.getStageId(), key -> new ArrayList<>())
          .add(node.getNodeId());
    });
    cache.put(pipelineId, meta);
    return meta;
  }

  private static class PipelineStageMeta {
    private List<PipelineStageBO> stages = Collections.emptyList();
    private Map<String, String> stageNameMap = new HashMap<>();
    private final Map<String, String> nodeStageMap = new HashMap<>();
    private final Map<String, List<String>> stageNodeMap = new HashMap<>();
  }

  /**
   * 老历史没有 current_stage_id，回退为最后一个未成功节点所属阶段
   */
  private String resolveCurrentStage(PipelineHistoryBO history, List<NodeRecordBO> records,
      Map<String, String> nodeStageMap) {
    if (StringUtils.isNotBlank(history.getCurrentStageId())) {
      return history.getCurrentStageId();
    }
    return records.stream()
        .filter(record -> !isSuccessStatus(record.getStatus()))
        .map(record -> nodeStageMap.get(record.getNodeId()))
        .filter(Objects::nonNull).findFirst().orElse(null);
  }

  private boolean isSuccessStatus(Integer status) {
    return Objects.equals(status, ProcessStatus.SUCCESS.getType())
        || Objects.equals(status, ProcessStatus.IGNORE_FAIL.getType());
  }

  public PipelineHistoryBO getLatestPipelineHistory(String serviceId, String pipelineId) {
    PipelineBO pipeline = checkPipeline(pipelineId);
    if (PipelineService.isSystemPipeline(pipeline)) {
      return pipelineHistoryRepository.getLatestPipelineHistory(pipelineId, serviceId);
    }
    if (!Objects.equals(pipeline.getServiceId(), serviceId)) {
      log.info("pipeline={} not belong serviceId={}", pipelineId, serviceId);
      throw new ApiException(ErrorCode.PIPELINE_NOT_BELONG_SERVICE);
    }
    return pipelineHistoryRepository.getLatestPipelineHistory(pipelineId);
  }

  private PipelineBO checkPipeline(String pipelineId) {
    PipelineBO pipelineBO = pipelineRepository.getPipeline(pipelineId);
    if (Objects.isNull(pipelineBO)) {
      log.info("can not find pipeline={}", pipelineId);
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
    return pipelineBO;
  }

  public PipelineExecuteInfo getPipeLineStatusDetail(String historyId) {
    PipelineHistoryBO pipelineHistory = getPipelineHistory(historyId);
    if (Objects.isNull(pipelineHistory)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
    List<NodeRecordBO> nodeRecords = recordService.getNodeRecordsByHistory(historyId);
    Map<String, NodeRecordBO> recordMap = nodeRecords.stream()
        .filter(nodeRecord -> Objects.nonNull(nodeRecord.getNodeId()))
        .collect(Collectors.toMap(NodeRecordBO::getNodeId, nodeRecord -> nodeRecord,
            (oldValue, newValue) -> newValue));
    List<NodeStatus> statusList = nodeRecords.stream().map(nodeRecord -> {
      NodeStatus nodeStatus = new NodeStatus();
      nodeStatus.setRecordId(nodeRecord.getRecordId());
      nodeStatus.setNodeId(nodeRecord.getNodeId());
      nodeStatus.setStatus(nodeRecord.getStatus());
      nodeStatus.setMessage(nodeRecord.getResult());
      return nodeStatus;
    }).collect(Collectors.toList());

    List<PipelineStageStatus> stageList =
        CollectionUtils.isNotEmpty(pipelineHistory.getStageSnapshots())
            ? buildStageStatusListBySnapshot(pipelineHistory.getStageSnapshots(), recordMap)
            : buildStageStatusList(pipelineHistory.getPipelineId(), recordMap);
    return PipelineExecuteInfo.builder().pipelineStatus(pipelineHistory.getPipelineStatus())
        .nodeStatusList(statusList)
        .stageList(stageList)
        .currentStageId(pipelineHistory.getCurrentStageId()).build();
  }

  /**
   * 按阶段分组节点状态，阶段状态由阶段内节点结果聚合
   */
  private List<PipelineStageStatus> buildStageStatusList(String pipelineId,
      Map<String, NodeRecordBO> recordMap) {
    List<PipelineStageBO> stages = pipelineStageRepository.sortPipelineNodes(pipelineId);
    if (CollectionUtils.isEmpty(stages)) {
      return Collections.emptyList();
    }
    Map<String, List<PipelineNodeBO>> stageNodeMap = pipelineNodeRepository.getPipelineNodes(pipelineId)
        .stream().collect(Collectors.groupingBy(PipelineNodeBO::getStageId));
    return stages.stream().map(stage -> {
      List<PipelineNodeBO> nodes = stageNodeMap.getOrDefault(stage.getStageId(),
          Collections.emptyList());
      List<NodeStatus> nodeStatusList = nodes.stream().map(node -> {
        NodeRecordBO record = recordMap.get(node.getNodeId());
        NodeStatus nodeStatus = new NodeStatus();
        nodeStatus.setNodeId(node.getNodeId());
        nodeStatus.setNodeName(node.getNodeName());
        nodeStatus.setActionId(Optional.ofNullable(node.getConfigDetail())
            .map(configDetail -> configDetail.getActionId()).orElse(null));
        if (Objects.nonNull(record)) {
          nodeStatus.setRecordId(record.getRecordId());
          nodeStatus.setStatus(record.getStatus());
          nodeStatus.setMessage(record.getResult());
        }
        return nodeStatus;
      }).collect(Collectors.toList());

      PipelineStageStatus stageStatus = new PipelineStageStatus();
      stageStatus.setStageId(stage.getStageId());
      stageStatus.setStageName(stage.getStageName());
      stageStatus.setStatus(aggregateStageStatus(nodeStatusList));
      stageStatus.setNodes(nodeStatusList);
      return stageStatus;
    }).collect(Collectors.toList());
  }

  /**
   * 按执行时的阶段快照还原阶段流程：阶段与节点名称取快照，状态取节点执行记录
   */
  private List<PipelineStageStatus> buildStageStatusListBySnapshot(
      List<PipelineStageSnapshot> stages, Map<String, NodeRecordBO> recordMap) {
    return stages.stream().map(stage -> {
      List<NodeStatus> nodeStatusList = Optional.ofNullable(stage.getNodes())
          .orElse(Collections.emptyList()).stream().map(node -> {
            NodeStatus nodeStatus = new NodeStatus();
            nodeStatus.setNodeId(node.getNodeId());
            nodeStatus.setNodeName(node.getNodeName());
            nodeStatus.setActionId(node.getActionId());
            NodeRecordBO record = recordMap.get(node.getNodeId());
            if (Objects.nonNull(record)) {
              nodeStatus.setRecordId(record.getRecordId());
              nodeStatus.setStatus(record.getStatus());
              nodeStatus.setMessage(record.getResult());
            }
            return nodeStatus;
          }).collect(Collectors.toList());

      PipelineStageStatus stageStatus = new PipelineStageStatus();
      stageStatus.setStageId(stage.getStageId());
      stageStatus.setStageName(stage.getStageName());
      stageStatus.setStatus(aggregateStageStatus(nodeStatusList));
      stageStatus.setNodes(nodeStatusList);
      return stageStatus;
    }).collect(Collectors.toList());
  }

  private Integer aggregateStageStatus(List<NodeStatus> nodes) {
    List<Integer> statusList = nodes.stream().map(NodeStatus::getStatus)
        .filter(Objects::nonNull).collect(Collectors.toList());
    if (statusList.isEmpty()) {
      return null;
    }
    boolean hasFail = statusList.stream().anyMatch(status -> ProcessStatus.exchange(status) != null
        && ProcessStatus.exchange(status).isFailStatus());
    if (hasFail) {
      return ProcessStatus.FAIL.getType();
    }
    boolean allSuccess = statusList.stream().allMatch(this::isSuccessStatus);
    if (allSuccess && statusList.size() == nodes.size()) {
      return ProcessStatus.SUCCESS.getType();
    }
    return ProcessStatus.RUNNING.getType();
  }

  /**
   * 开发/预发环境失败的流水线记录支持重试：由 master 重置历史并从失败节点继续执行
   */
  public boolean retryPipelineHistory(String historyId) {
    if (StringUtils.isBlank(historyId)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
    PipelineHistoryBO history = pipelineHistoryRepository.getPipelineHistory(historyId);
    if (Objects.isNull(history)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
    PipelineBO pipeline = pipelineRepository.getPipeline(history.getPipelineId());
    if (Objects.isNull(pipeline)) {
      throw new ApiException(ErrorCode.NOT_FOUND_PIPELINE);
    }
    String stage = StringUtils.isNotBlank(history.getStage())
        ? history.getStage() : pipeline.getStage();
    boolean retryableStage = StringUtils.isBlank(stage)
        || Objects.equals(PipelineBO.STAGE_DEV, stage)
        || Objects.equals(PipelineBO.STAGE_STAGING, stage);
    if (!retryableStage || PipelineService.isSystemPipeline(pipeline)) {
      throw new ApiException(ErrorCode.PIPELINE_RETRY_STAGE_INVALID);
    }
    Integer status = history.getPipelineStatus();
    if (!Objects.equals(status, ProcessStatus.FAIL.getType())
        && !Objects.equals(status, ProcessStatus.TIMEOUT.getType())) {
      throw new ApiException(ErrorCode.PIPELINE_STATUS_NOT_RETRYABLE);
    }
    String serviceId = StringUtils.isNotBlank(history.getServiceId())
        ? history.getServiceId() : pipeline.getServiceId();
    PipelineHistoryBO latestHistory = pipelineHistoryRepository.getLatestPipelineHistory(
        pipeline.getPipelineId(), serviceId);
    if (Objects.nonNull(latestHistory) && Objects.equals(latestHistory.getPipelineStatus(),
        ProcessStatus.RUNNING.getType())) {
      throw new ApiException(ErrorCode.PIPELINE_IS_RUNNING);
    }
    boolean result = masterCommand.retryPipelineHistory(historyId);
    if (!result) {
      throw new ApiException(ErrorCode.PIPELINE_RETRY_FAILED);
    }
    return true;
  }

  public boolean deleteByPipelineId(String pipelineId) {
    checkPipeline(pipelineId);
    return masterCommand.deletePipelineHistory(pipelineId);
  }
}
