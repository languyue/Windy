package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.zj.contract.model.pipeline.ConfigDetail;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.entity.bo.pipeline.PipelineBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import org.junit.jupiter.api.Test;

public class PrPipelineValidatorTest {

  @Test
  void nonPrStageShouldPassWithoutNodes() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    assertDoesNotThrow(() -> PrPipelineValidator.validate(PipelineBO.STAGE_DEV, null,
        actionRepository));
  }

  @Test
  void prStageShouldRequireBothReviewAndMergeNodes() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    when(actionRepository.getAction("a-review")).thenReturn(action("a-review", "PR_REVIEW"));
    when(actionRepository.getAction("a-merge")).thenReturn(action("a-merge", "PR_MERGE"));

    assertDoesNotThrow(() -> PrPipelineValidator.validate(PipelineBO.STAGE_PR,
        Collections.singletonList(stage(node("n1", "a-review"), node("n2", "a-merge"))),
        actionRepository));
  }

  @Test
  void prStageWithoutMergeNodeShouldFail() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    when(actionRepository.getAction("a-review")).thenReturn(action("a-review", "PR_REVIEW"));
    assertThrows(ApiException.class, () -> PrPipelineValidator.validate(PipelineBO.STAGE_PR,
        Collections.singletonList(stage(node("n1", "a-review"))), actionRepository));
  }

  @Test
  void prStageWithoutAnyNodeShouldFail() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    assertThrows(ApiException.class, () -> PrPipelineValidator.validate(PipelineBO.STAGE_PR,
        Collections.emptyList(), actionRepository));
  }

  @Test
  void nonPrStageWithArtifactNodeShouldFail() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    when(actionRepository.getAction("a-artifact")).thenReturn(action("a-artifact", "ARTIFACT"));
    assertThrows(ApiException.class, () -> PrPipelineValidator.validate(PipelineBO.STAGE_DEV,
        Collections.singletonList(stage(node("n1", "a-artifact"))), actionRepository));
  }

  @Test
  void prStageShouldAllowArtifactNode() {
    IPipelineActionQueryRepository actionRepository = mock(IPipelineActionQueryRepository.class);
    when(actionRepository.getAction("a-review")).thenReturn(action("a-review", "PR_REVIEW"));
    when(actionRepository.getAction("a-merge")).thenReturn(action("a-merge", "PR_MERGE"));
    when(actionRepository.getAction("a-artifact")).thenReturn(action("a-artifact", "ARTIFACT"));
    assertDoesNotThrow(() -> PrPipelineValidator.validate(PipelineBO.STAGE_PR,
        Collections.singletonList(
            stage(node("n1", "a-review"), node("n2", "a-merge"), node("n3", "a-artifact"))),
        actionRepository));
  }

  private PipelineActionBO action(String actionId, String executeType) {
    PipelineActionBO action = new PipelineActionBO();
    action.setActionId(actionId);
    action.setExecuteType(executeType);
    return action;
  }

  private PipelineStageBO stage(PipelineNodeBO... nodes) {
    PipelineStageBO stage = new PipelineStageBO();
    stage.setNodes(Arrays.asList(nodes));
    return stage;
  }

  private PipelineNodeBO node(String nodeId, String actionId) {
    PipelineNodeBO node = new PipelineNodeBO();
    node.setNodeId(nodeId);
    ConfigDetail detail = new ConfigDetail();
    detail.setActionId(actionId);
    node.setConfigDetail(detail);
    return node;
  }
}
