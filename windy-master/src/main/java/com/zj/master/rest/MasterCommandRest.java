package com.zj.master.rest;

import com.zj.contract.model.rpc.command.ApproveCommand;
import com.zj.contract.model.rpc.command.PipelineHistoryCommand;
import com.zj.contract.model.rpc.command.PrNodeSyncCommand;
import com.zj.contract.model.rpc.command.TaskRecordCommand;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.master.service.MasterCommandService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * console 下发的运行态命令入口。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/master/command")
public class MasterCommandRest {

  private final MasterCommandService masterCommandService;

  public MasterCommandRest(MasterCommandService masterCommandService) {
    this.masterCommandService = masterCommandService;
  }

  @PostMapping("/approve")
  public ResponseMeta<Boolean> approveNode(@RequestBody ApproveCommand command) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.approveNode(command));
  }

  @PostMapping("/history")
  public ResponseMeta<String> createPipelineHistory(@RequestBody PipelineHistoryCommand command) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.createPipelineHistory(command));
  }

  @PostMapping("/task-record")
  public ResponseMeta<String> createTaskRecord(@RequestBody TaskRecordCommand command) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.createTaskRecord(command));
  }

  @DeleteMapping("/history/{pipelineId}")
  public ResponseMeta<Boolean> deletePipelineHistory(@PathVariable("pipelineId") String pipelineId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deletePipelineHistory(pipelineId));
  }

  @DeleteMapping("/deployment/{deploymentId}")
  public ResponseMeta<Boolean> deleteDeployment(@PathVariable("deploymentId") String deploymentId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteDeployment(deploymentId));
  }

  @PostMapping("/history/{historyId}/retry")
  public ResponseMeta<Boolean> retryPipelineHistory(@PathVariable("historyId") String historyId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.retryPipelineHistory(historyId));
  }

  @PostMapping("/node-record")
  public ResponseMeta<Boolean> deleteNodeRecords(@RequestBody List<String> nodeIds) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteNodeRecords(nodeIds));
  }

  @DeleteMapping("/task-record/{recordId}")
  public ResponseMeta<Boolean> deleteTaskRecord(@PathVariable("recordId") String recordId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteTaskRecord(recordId));
  }

  @PostMapping("/task-records")
  public ResponseMeta<Boolean> deleteTaskRecords(@RequestBody List<String> recordIds) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteTaskRecords(recordIds));
  }

  @DeleteMapping("/feature-history/{historyId}")
  public ResponseMeta<Boolean> deleteFeatureHistory(@PathVariable("historyId") String historyId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteFeatureHistory(historyId));
  }

  @PostMapping("/feature-histories")
  public ResponseMeta<Boolean> deleteFeatureHistories(@RequestBody List<String> historyIds) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.deleteFeatureHistories(historyIds));
  }

  @PostMapping("/feature-histories/features")
  public ResponseMeta<Boolean> deleteFeatureHistoriesByFeatureIds(@RequestBody List<String> featureIds) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        masterCommandService.deleteFeatureHistoriesByFeatureIds(featureIds));
  }

  @PostMapping("/environment/{envId}/ports/release")
  public ResponseMeta<Boolean> releaseEnvironmentPorts(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        masterCommandService.releaseEnvironmentPorts(envId));
  }

  @PostMapping("/pr/node/sync")
  public ResponseMeta<Boolean> syncPrNode(@RequestBody PrNodeSyncCommand command) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, masterCommandService.syncPrNode(command));
  }
}
