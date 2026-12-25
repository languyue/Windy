package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.pipeline.entity.dto.PipelineRollbackDto;
import com.zj.pipeline.entity.dto.PipelineRollbackResultDto;
import com.zj.pipeline.service.PipelineArtifactService;
import com.zj.pipeline.service.PipelineService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 不可变制品与阶段部署记录查询。
 *
 * @author guyuelan
 */
@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.artifact", targetType = "PIPELINE_ARTIFACT")
public class PipelineArtifactRest {

  private final PipelineArtifactService artifactService;
  private final PipelineService pipelineService;

  public PipelineArtifactRest(PipelineArtifactService artifactService,
      PipelineService pipelineService) {
    this.artifactService = artifactService;
    this.pipelineService = pipelineService;
  }

  @ResponseBody
  @GetMapping("/{serviceId}/artifacts")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PageSize<PipelineArtifactBO>> listArtifacts(
      @NotNull @PathVariable("serviceId") String serviceId,
      @RequestParam(value = "page", defaultValue = "1") Integer page,
      @RequestParam(value = "size", defaultValue = "10") Integer size,
      @RequestParam(value = "version", required = false) String version,
      @RequestParam(value = "type", required = false) String type,
      @RequestParam(value = "status", required = false) Integer status) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        artifactService.listArtifacts(serviceId, version, type, status, page, size));
  }

  @ResponseBody
  @GetMapping("/artifact/{artifactId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PipelineArtifactBO> getArtifactDetail(
      @NotNull @PathVariable("artifactId") String artifactId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, artifactService.getArtifactDetail(artifactId));
  }

  @ResponseBody
  @GetMapping("/{serviceId}/deployments")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PipelineDeploymentBO>> getDeployments(
      @NotNull @PathVariable("serviceId") String serviceId,
      @RequestParam(value = "stage", required = false) String stage) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        artifactService.getCurrentDeployments(serviceId, stage));
  }

  @ResponseBody
  @GetMapping("/{serviceId}/deployment/histories")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PageSize<PipelineDeploymentBO>> listDeploymentHistories(
      @NotNull @PathVariable("serviceId") String serviceId,
      @RequestParam(value = "stage", required = false) String stage,
      @RequestParam(value = "page", defaultValue = "1") Integer page,
      @RequestParam(value = "size", defaultValue = "10") Integer size) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        artifactService.listDeploymentHistories(serviceId, stage, page, size));
  }

  @ResponseBody
  @DeleteMapping("/{serviceId}/deployment/{deploymentId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p1")
  public ResponseMeta<Boolean> deleteDeployment(
      @NotNull @PathVariable("serviceId") String serviceId,
      @NotNull @PathVariable("deploymentId") String deploymentId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        artifactService.deleteDeployment(serviceId, deploymentId));
  }

  @ResponseBody
  @PostMapping("/{serviceId}/rollback")
  @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
  @DigestEvent(module = Module.PIPELINE, event = "pipeline.rollback.trigger")
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<PipelineRollbackResultDto> rollback(
      @NotNull @PathVariable("serviceId") String serviceId,
      @RequestBody(required = false) PipelineRollbackDto rollbackDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, pipelineService.rollback(serviceId, rollbackDto));
  }
}
