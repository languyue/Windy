package com.zj.master.rest;

import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.master.service.RecordQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/5/11
 */
@RestController
@RequestMapping("/v1/devops/master")
public class RecordStatusQueryRest {

  private final RecordQueryService recordQueryService;

  public RecordStatusQueryRest(RecordQueryService recordQueryService) {
    this.recordQueryService = recordQueryService;
  }

  @GetMapping("/record/{recordId}")
  public ResponseMeta<NodeRecordStatus> getRecord(@PathVariable("recordId") String recordId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, recordQueryService.getRecord(recordId));
  }

  @GetMapping("/task/{taskRecordId}/status")
  public ResponseStatusModel getTaskStatus(@PathVariable("taskRecordId") String taskRecordId) {
    return recordQueryService.getTaskStatus(taskRecordId);
  }


}
