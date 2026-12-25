package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.entity.bo.pipeline.NodeStatus;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineExecuteInfo;
import com.zj.domain.entity.bo.pipeline.PipelineHistoryBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageSnapshot;
import com.zj.domain.entity.bo.pipeline.PipelineStageStatus;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineHistoryQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineQueryRepository;
import com.zj.domain.repository.pipeline.IPipelineStageQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 执行历史的阶段进度聚合：有执行时快照的历史按快照回算，不受流水线后续编排变更影响；
 * 没有快照的老历史回退到当前编排。
 */
public class PipelineHistoryServiceTest {

  private static final String PIPELINE_ID = "pipeline-1";
  private static final String HISTORY_ID = "history-1";
  private static final String BUILD_STAGE = "stage-build";
  private static final String DEPLOY_STAGE = "stage-deploy";
  private static final String BUILD_NODE = "node-build";
  private static final String UPLOAD_NODE = "node-upload";

  private NodeRecordService recordService;
  private IPipelineQueryRepository pipelineRepository;
  private IPipelineHistoryQueryRepository historyRepository;
  private IPipelineStageQueryRepository stageRepository;
  private IPipelineNodeQueryRepository nodeRepository;
  private IUserQueryRepository userRepository;
  private PipelineHistoryService historyService;

  @BeforeEach
  void setUp() {
    recordService = mock(NodeRecordService.class);
    pipelineRepository = mock(IPipelineQueryRepository.class);
    historyRepository = mock(IPipelineHistoryQueryRepository.class);
    stageRepository = mock(IPipelineStageQueryRepository.class);
    nodeRepository = mock(IPipelineNodeQueryRepository.class);
    IMasterCommand masterCommand = mock(IMasterCommand.class);
    userRepository = mock(IUserQueryRepository.class);
    historyService = new PipelineHistoryService(recordService, pipelineRepository,
        historyRepository, stageRepository, nodeRepository, masterCommand, userRepository);
  }

  @Test
  void listHistoriesShouldAggregateAllDoneByStageSnapshot() {
    PipelineHistoryBO history = snapshotHistory();
    history.setCurrentStageId(DEPLOY_STAGE);
    history.setStageSnapshots(snapshot());
    when(pipelineRepository.getPipeline(PIPELINE_ID)).thenReturn(new PipelineBO());
    when(historyRepository.listPipelineHistories(PIPELINE_ID, null, null, null, null, 1, 10))
        .thenReturn(new PageSize<>(Collections.singletonList(history)));
    when(recordService.getRecordSummariesByHistories(Collections.singletonList(HISTORY_ID)))
        .thenReturn(Arrays.asList(
            record(HISTORY_ID, BUILD_NODE, ProcessStatus.SUCCESS.getType()),
            record(HISTORY_ID, UPLOAD_NODE, ProcessStatus.SUCCESS.getType())));

    PageSize<PipelineHistoryBO> result = historyService.listPipelineHistories(PIPELINE_ID, null,
        null, null, null, 1, 10);

    PipelineHistoryBO filled = result.getData().get(0);
    assertEquals(2, filled.getStageTotal(), "阶段总数应取执行时的快照阶段数");
    assertEquals(2, filled.getStageDone(), "快照内两个阶段的节点均成功");
    assertEquals(DEPLOY_STAGE, filled.getCurrentStageId());
    assertEquals("环境部署", filled.getCurrentStageName());
    verify(stageRepository, never()).sortPipelineNodes(anyString());
    verify(nodeRepository, never()).getPipelineNodes(anyString());
  }

  @Test
  void listHistoriesShouldFillExecutorDisplayNameByNickName() {
    PipelineHistoryBO history = snapshotHistory();
    history.setExecutor("u-1");
    history.setStageSnapshots(snapshot());
    UserBO user = new UserBO();
    user.setUserId("u-1");
    user.setUserName("zhangsan");
    user.setNickName("张三");
    when(pipelineRepository.getPipeline(PIPELINE_ID)).thenReturn(new PipelineBO());
    when(historyRepository.listPipelineHistories(PIPELINE_ID, null, null, null, null, 1, 10))
        .thenReturn(new PageSize<>(Collections.singletonList(history)));
    when(userRepository.getUserByUserList(Collections.singletonList("u-1")))
        .thenReturn(Collections.singletonList(user));
    when(recordService.getRecordSummariesByHistories(Collections.singletonList(HISTORY_ID)))
        .thenReturn(Collections.emptyList());

    PageSize<PipelineHistoryBO> result = historyService.listPipelineHistories(PIPELINE_ID, null,
        null, null, null, 1, 10);

    assertEquals("张三", result.getData().get(0).getExecutorName(), "执行人展示名应优先取昵称");
  }

  @Test
  void listHistoriesShouldCountFailedStageByStageSnapshot() {
    PipelineHistoryBO history = snapshotHistory();
    history.setCurrentStageId(DEPLOY_STAGE);
    history.setStageSnapshots(snapshot());
    history.setPipelineStatus(ProcessStatus.FAIL.getType());
    when(pipelineRepository.getPipeline(PIPELINE_ID)).thenReturn(new PipelineBO());
    when(historyRepository.listPipelineHistories(PIPELINE_ID, null, null, null, null, 1, 10))
        .thenReturn(new PageSize<>(Collections.singletonList(history)));
    when(recordService.getRecordSummariesByHistories(Collections.singletonList(HISTORY_ID)))
        .thenReturn(Arrays.asList(
            record(HISTORY_ID, BUILD_NODE, ProcessStatus.SUCCESS.getType()),
            record(HISTORY_ID, UPLOAD_NODE, ProcessStatus.FAIL.getType())));

    PageSize<PipelineHistoryBO> result = historyService.listPipelineHistories(PIPELINE_ID, null,
        null, null, null, 1, 10);

    PipelineHistoryBO filled = result.getData().get(0);
    assertEquals(2, filled.getStageTotal());
    assertEquals(1, filled.getStageDone(), "环境部署阶段的节点失败不计入完成阶段");
    assertEquals("环境部署", filled.getCurrentStageName());
  }

  @Test
  void listHistoriesWithoutSnapshotShouldFallbackToCurrentTopology() {
    PipelineHistoryBO history = snapshotHistory();
    history.setStageSnapshots(null);
    when(pipelineRepository.getPipeline(PIPELINE_ID)).thenReturn(new PipelineBO());
    when(historyRepository.listPipelineHistories(PIPELINE_ID, null, null, null, null, 1, 10))
        .thenReturn(new PageSize<>(Collections.singletonList(history)));
    when(recordService.getRecordSummariesByHistories(Collections.singletonList(HISTORY_ID)))
        .thenReturn(Arrays.asList(
            record(HISTORY_ID, BUILD_NODE, ProcessStatus.SUCCESS.getType()),
            record(HISTORY_ID, "deleted-node", ProcessStatus.SUCCESS.getType())));
    when(stageRepository.sortPipelineNodes(PIPELINE_ID)).thenReturn(Arrays.asList(
        stageModel(BUILD_STAGE, "构建"), stageModel(DEPLOY_STAGE, "环境部署")));
    when(nodeRepository.getPipelineNodes(PIPELINE_ID)).thenReturn(Arrays.asList(
        nodeModel(BUILD_NODE, BUILD_STAGE), nodeModel("current-deploy-node", DEPLOY_STAGE)));

    PageSize<PipelineHistoryBO> result = historyService.listPipelineHistories(PIPELINE_ID, null,
        null, null, null, 1, 10);

    PipelineHistoryBO filled = result.getData().get(0);
    assertEquals(2, filled.getStageTotal());
    assertEquals(1, filled.getStageDone());
  }

  @Test
  void statusDetailShouldBuildStageListFromSnapshot() {
    PipelineHistoryBO history = snapshotHistory();
    history.setCurrentStageId(DEPLOY_STAGE);
    history.setPipelineStatus(ProcessStatus.FAIL.getType());
    history.setStageSnapshots(snapshot());
    when(historyRepository.getPipelineHistory(HISTORY_ID)).thenReturn(history);
    when(recordService.getNodeRecordsByHistory(HISTORY_ID)).thenReturn(Arrays.asList(
        fullRecord(HISTORY_ID, BUILD_NODE, ProcessStatus.SUCCESS.getType()),
        fullRecord(HISTORY_ID, UPLOAD_NODE, ProcessStatus.FAIL.getType())));

    PipelineExecuteInfo info = historyService.getPipeLineStatusDetail(HISTORY_ID);

    assertEquals(2, info.getStageList().size());
    PipelineStageStatus buildStage = info.getStageList().get(0);
    assertEquals(BUILD_STAGE, buildStage.getStageId());
    assertEquals(ProcessStatus.SUCCESS.getType(), buildStage.getStatus());

    PipelineStageStatus deployStage = info.getStageList().get(1);
    assertEquals(DEPLOY_STAGE, deployStage.getStageId());
    assertEquals("环境部署", deployStage.getStageName());
    assertEquals(ProcessStatus.FAIL.getType(), deployStage.getStatus());
    assertEquals(1, deployStage.getNodes().size());
    NodeStatus uploadStatus = deployStage.getNodes().get(0);
    assertEquals(UPLOAD_NODE, uploadStatus.getNodeId());
    assertEquals("上传制品", uploadStatus.getNodeName());
    assertEquals(ProcessStatus.FAIL.getType(), uploadStatus.getStatus());
    verify(stageRepository, never()).sortPipelineNodes(anyString());
    verify(nodeRepository, never()).getPipelineNodes(anyString());
  }

  private static PipelineHistoryBO snapshotHistory() {
    PipelineHistoryBO history = new PipelineHistoryBO();
    history.setHistoryId(HISTORY_ID);
    history.setPipelineId(PIPELINE_ID);
    history.setPipelineStatus(ProcessStatus.SUCCESS.getType());
    return history;
  }

  private static List<PipelineStageSnapshot> snapshot() {
    return Arrays.asList(
        snapshotStage(BUILD_STAGE, "构建", snapshotNode(BUILD_NODE, "代码构建", "action-build")),
        snapshotStage(DEPLOY_STAGE, "环境部署",
            snapshotNode(UPLOAD_NODE, "上传制品", "action-upload")));
  }

  private static PipelineStageSnapshot snapshotStage(String stageId, String stageName,
      PipelineStageSnapshot.NodeSnapshot... nodes) {
    PipelineStageSnapshot stage = new PipelineStageSnapshot();
    stage.setStageId(stageId);
    stage.setStageName(stageName);
    stage.setNodes(Arrays.asList(nodes));
    return stage;
  }

  private static PipelineStageSnapshot.NodeSnapshot snapshotNode(String nodeId, String nodeName,
      String actionId) {
    PipelineStageSnapshot.NodeSnapshot node = new PipelineStageSnapshot.NodeSnapshot();
    node.setNodeId(nodeId);
    node.setNodeName(nodeName);
    node.setActionId(actionId);
    return node;
  }

  private static PipelineStageBO stageModel(String stageId, String stageName) {
    PipelineStageBO stage = new PipelineStageBO();
    stage.setStageId(stageId);
    stage.setStageName(stageName);
    return stage;
  }

  private static PipelineNodeBO nodeModel(String nodeId, String stageId) {
    PipelineNodeBO node = new PipelineNodeBO();
    node.setNodeId(nodeId);
    node.setNodeName(nodeId);
    node.setStageId(stageId);
    node.setPipelineId(PIPELINE_ID);
    return node;
  }

  private static NodeRecordBO record(String historyId, String nodeId, Integer status) {
    NodeRecordBO record = new NodeRecordBO();
    record.setHistoryId(historyId);
    record.setNodeId(nodeId);
    record.setStatus(status);
    return record;
  }

  private static NodeRecordBO fullRecord(String historyId, String nodeId, Integer status) {
    NodeRecordBO record = record(historyId, nodeId, status);
    record.setRecordId("record-" + nodeId);
    record.setResult(Collections.singletonList("result-" + nodeId));
    return record;
  }
}
