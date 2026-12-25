package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.pipeline.PipelineStageBO;
import com.zj.domain.repository.pipeline.IPipelineStageCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流水线阶段服务委托仓储方法回归。
 *
 * @author guyuelan
 */
public class PipelineStageServiceTest {

  private IPipelineStageCommandRepository repository;
  private PipelineStageService service;

  @BeforeEach
  void setUp() {
    repository = mock(IPipelineStageCommandRepository.class);
    service = new PipelineStageService(repository);
  }

  @Test
  void methodsShouldDelegateToRepository() {
    PipelineStageBO stage = new PipelineStageBO();
    stage.setStageId("stage-1");
    List<String> ids = Arrays.asList("stage-1", "stage-2");
    List<PipelineStageBO> stages = Collections.singletonList(stage);
    when(repository.deletePipelineStages(ids)).thenReturn(true);
    when(repository.getPipelineStage("stage-1")).thenReturn(stage);
    when(repository.updateStage(stage)).thenReturn(true);
    when(repository.deleteStagesByPipelineId("pipeline-1")).thenReturn(true);
    when(repository.sortPipelineNodes("pipeline-1")).thenReturn(stages);

    assertTrue(service.deletePipelineStages(ids));
    assertEquals(stage, service.getPipelineStage("stage-1"));
    assertTrue(service.updateStage(stage));
    assertTrue(service.deleteStagesByPipelineId("pipeline-1"));
    service.saveStage(stage);
    assertEquals(stages, service.sortPipelineNodes("pipeline-1"));

    verify(repository).deletePipelineStages(ids);
    verify(repository).getPipelineStage("stage-1");
    verify(repository).updateStage(stage);
    verify(repository).deleteStagesByPipelineId("pipeline-1");
    verify(repository).saveStage(stage);
    verify(repository).sortPipelineNodes("pipeline-1");
  }
}
