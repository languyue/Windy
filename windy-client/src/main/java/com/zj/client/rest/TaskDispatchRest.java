package com.zj.client.rest;

import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.contract.model.feature.exec.GenerateParam;
import com.zj.contract.model.feature.exec.FeatureExecuteParam;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.client.service.TaskDispatchService;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.model.dispatch.StopDispatch;
import com.zj.contract.support.exception.ErrorCode;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@RestController
@RequestMapping("/v1/client")
public class TaskDispatchRest {

  private final TaskDispatchService taskDispatchService;

  public TaskDispatchRest(TaskDispatchService taskDispatchService) {
    this.taskDispatchService = taskDispatchService;
  }

  @PostMapping("/dispatch/generate")
  @DigestEvent(module = Module.FEATURE, event = "feature.generate.start")
  public ResponseMeta<Boolean> dispatchGenerate(@RequestBody GenerateParam generate) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskDispatchService.runGenerate(generate));
  }

  @PostMapping("/dispatch/feature")
  @DigestEvent(module = Module.FEATURE, event = "feature.execute.start")
  public ResponseMeta<Boolean> dispatchFeature(@RequestBody FeatureExecuteParam featureParam) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskDispatchService.runFeature(featureParam));
  }

  @PostMapping("/dispatch/pipeline")
  @DigestEvent(module = Module.PIPELINE, event = "pipeline.node.start")
  public ResponseMeta<Boolean> createTask(@RequestBody TaskNode taskNode) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskDispatchService.runPipeline(taskNode));
  }

  @PutMapping("/task/stop")
  @DigestEvent(module = Module.PIPELINE, event = "pipeline.node.stop")
  public ResponseMeta<Boolean> stopTask(@RequestBody StopDispatch stopDispatch) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskDispatchService.stopDispatch(stopDispatch));
  }
}
