package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.pipeline.entity.dto.ApprovalInfo;
import com.zj.pipeline.service.NodeRecordService;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author guyuelan
 * @since 2023/5/9
 */
@RestController
@RequestMapping("/v1/devops/pipeline")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.node-record", targetType = "NODE_RECORD")
public class NodeRecordRest {
  private final NodeRecordService nodeRecordService;

  public NodeRecordRest(NodeRecordService nodeRecordService) {
    this.nodeRecordService = nodeRecordService;
  }

  @PutMapping("/node/approval")
  @RequiresPermission(PermissionPoint.PIPELINE_APPROVE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<Boolean> approvalNode(@RequestBody ApprovalInfo approvalInfo) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, nodeRecordService.approval(approvalInfo));
  }
}
