package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.PublishBindBO;
import com.zj.pipeline.service.PublishService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * @author guyuelan
 * @since 2023/6/28
 */
@RestController
@RequestMapping("/v1/devops/pipeline")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.publish", targetType = "PUBLISH")
public class PublishRest {

  private final PublishService publishService;

  public PublishRest(PublishService publishService) {
    this.publishService = publishService;
  }

  @PostMapping("/publish")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> createPublish(@Validated @RequestBody PublishBindBO publishBind) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, publishService.createPublish(publishBind));
  }

  @PutMapping("/publish")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updatePublish(@RequestBody PublishBindBO publishBind) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, publishService.updatePublish(publishBind));
  }

  @GetMapping("/{serviceId}/publishes")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PublishBindBO>> getPublishes(@PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, publishService.getPublishes(serviceId));
  }

  @DeleteMapping("/publish/{publishId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deletePublish(@PathVariable("publishId") String publishId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, publishService.deletePublish(publishId));
  }
}
