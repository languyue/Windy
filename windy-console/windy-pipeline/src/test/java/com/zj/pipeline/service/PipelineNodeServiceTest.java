package com.zj.pipeline.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.repository.pipeline.IPipelineNodeCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * 流水线节点服务委托仓储方法回归。
 *
 * @author guyuelan
 */
public class PipelineNodeServiceTest {

  private IPipelineNodeCommandRepository repository;
  private PipelineNodeService service;

  @BeforeEach
  void setUp() {
    repository = mock(IPipelineNodeCommandRepository.class);
    service = new PipelineNodeService(repository);
  }

  @Test
  void methodsShouldDelegateToRepository() {
    PipelineNodeBO node = new PipelineNodeBO();
    node.setNodeId("node-1");
    List<String> ids = Arrays.asList("node-1", "node-2");
    List<PipelineNodeBO> nodes = Collections.singletonList(node);
    when(repository.deleteNodeIds(ids)).thenReturn(true);
    when(repository.deleteByPipelineId("pipeline-1")).thenReturn(true);
    when(repository.getPipelineNodes("pipeline-1")).thenReturn(nodes);

    assertTrue(service.deleteNodeIds(ids));
    service.updateNode(node);
    assertTrue(service.deleteByPipeline("pipeline-1"));
    service.saveNode(node);
    assertEquals(nodes, service.getPipelineNodes("pipeline-1"));

    verify(repository).deleteNodeIds(ids);
    verify(repository).updateNode(node);
    verify(repository).deleteByPipelineId("pipeline-1");
    verify(repository).saveNode(node);
    verify(repository).getPipelineNodes("pipeline-1");
  }
}
