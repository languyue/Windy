package com.zj.pipeline.rest;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelineArtifactBO;
import com.zj.domain.entity.bo.pipeline.PipelineDeploymentBO;
import com.zj.pipeline.service.PipelineArtifactService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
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
public class PipelineArtifactRest {

  private final PipelineArtifactService artifactService;

  public PipelineArtifactRest(PipelineArtifactService artifactService) {
    this.artifactService = artifactService;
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
}
