package com.zj.master.dispatch.pipeline;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.model.pipeline.node.TaskNode;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

public class PipelineTaskTest {

  @Test
  void dispatchAndCompleteMarksAreIdempotentAndNullSafe() {
    PipelineTask task = new PipelineTask();
    assertFalse(task.markDispatched(null));
    assertFalse(task.markCompleted(null));
    assertTrue(task.markDispatched("n-1"));
    assertFalse(task.markDispatched("n-1"));
    assertTrue(task.markCompleted("n-1"));
    assertFalse(task.markCompleted("n-1"));
    assertTrue(task.isDispatched("n-1"));
    assertTrue(task.isCompleted("n-1"));
    assertFalse(task.isCompleted("n-2"));
  }

  @Test
  void remainingCountShouldCountUndispatchedNodes() {
    PipelineTask task = new PipelineTask();
    assertEquals(0, task.remainingCount());
    TaskNode first = new TaskNode();
    first.setNodeId("n-1");
    TaskNode second = new TaskNode();
    second.setNodeId("n-2");
    task.addAll(Arrays.asList(first, second));
    assertEquals(2, task.remainingCount());
    task.markDispatched("n-1");
    assertEquals(1, task.remainingCount());
    task.markDispatched("n-2");
    assertEquals(0, task.remainingCount());
  }
}
