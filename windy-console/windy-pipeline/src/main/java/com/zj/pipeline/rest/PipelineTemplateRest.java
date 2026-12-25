package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.PipelineTemplateBO;
import com.zj.pipeline.entity.dto.PipelineApplyResultDto;
import com.zj.pipeline.entity.dto.PipelineSystemPipelineDto;
import com.zj.pipeline.entity.dto.PipelineTemplateApplyDto;
import com.zj.pipeline.entity.dto.PipelineTemplateCopyDto;
import com.zj.pipeline.entity.dto.PipelineTemplateDto;
import com.zj.pipeline.service.PipelineTemplateService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 流水线模版管理。
 *
 * @author guyuelan
 */
@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.template", targetType = "PIPELINE_TEMPLATE")
public class PipelineTemplateRest {

  private final PipelineTemplateService templateService;

  public PipelineTemplateRest(PipelineTemplateService templateService) {
    this.templateService = templateService;
  }

  @ResponseBody
  @GetMapping("/templates")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PageSize<PipelineTemplateBO>> listTemplates(
      @RequestParam(value = "page", defaultValue = "1") Integer page,
      @RequestParam(value = "size", defaultValue = "10") Integer size,
      @RequestParam(value = "name", required = false) String name,
      @RequestParam(value = "stage", required = false) String stage) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.listTemplates(name, stage, page, size));
  }

  @ResponseBody
  @GetMapping("/template/{templateId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PipelineTemplateBO> getTemplate(
      @NotNull @PathVariable("templateId") String templateId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.getTemplate(templateId));
  }

  @ResponseBody
  @PostMapping("/template")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<String> createTemplate(
      @Validated @NotNull @RequestBody PipelineTemplateDto templateDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.createTemplate(templateDto));
  }

  @ResponseBody
  @PutMapping("/template")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updateTemplate(
      @Validated @NotNull @RequestBody PipelineTemplateDto templateDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.updateTemplate(templateDto));
  }

  @ResponseBody
  @DeleteMapping("/template/{templateId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteTemplate(
      @NotNull @PathVariable("templateId") String templateId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.deleteTemplate(templateId));
  }

  @ResponseBody
  @PostMapping("/template/{templateId}/copy")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<String> copyTemplate(@NotNull @PathVariable("templateId") String templateId,
      @Validated @NotNull @RequestBody PipelineTemplateCopyDto copyDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.copyTemplate(templateId, copyDto));
  }

  @ResponseBody
  @PostMapping("/template/{templateId}/apply")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<PipelineApplyResultDto> applyTemplate(
      @NotNull @PathVariable("templateId") String templateId,
      @Validated @NotNull @RequestBody PipelineTemplateApplyDto applyDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        templateService.applyTemplate(templateId, applyDto));
  }

  @ResponseBody
  @GetMapping("/system/pipelines")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PipelineSystemPipelineDto>> listSystemPipelines() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, templateService.listSystemPipelines());
  }

  @ResponseBody
  @GetMapping("/system/service-pipelines")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PipelineSystemPipelineDto>> listServicePipelines(
      @RequestParam("stage") String stage,
      @RequestParam(value = "serviceId", required = false) String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        templateService.listServicePipelines(stage, serviceId));
  }

  @ResponseBody
  @DeleteMapping("/system/service-pipeline/{serviceId}/{stage}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> removeServicePipeline(
      @NotNull @PathVariable("serviceId") String serviceId,
      @NotNull @PathVariable("stage") String stage) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        templateService.removeServicePipeline(serviceId, stage));
  }
}
