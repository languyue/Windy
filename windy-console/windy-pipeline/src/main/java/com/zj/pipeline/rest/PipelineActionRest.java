package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.pipeline.service.PipelineActionService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/3/27
 */
@RestController
@RequestMapping("/v1/devops/pipeline")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.action", targetType = "PIPELINE_ACTION")
public class PipelineActionRest {

  private final PipelineActionService service;

  public PipelineActionRest(PipelineActionService service) {
    this.service = service;
  }

  @PostMapping("/actions")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> createAction(@RequestBody PipelineActionBO actionDto) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS,service.createAction(actionDto));
  }

  @PutMapping("/action")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updateAction(@RequestBody PipelineActionBO actionDto) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS,service.updateAction(actionDto));
  }

  @GetMapping("/action/{actionId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PipelineActionBO> getAction(@PathVariable("actionId") String actionId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, service.getAction(actionId));
  }

  @DeleteMapping("/action/{actionId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteAction(@PathVariable("actionId") String actionId) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS,service.deleteAction(actionId));
  }

  @GetMapping("/actions")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public PageSize<PipelineActionBO> getActions(@RequestParam("page") Integer page,
                                               @RequestParam("size") Integer size, @RequestParam("name") String name) {
    return service.getActions(page, size, name);
  }
}
