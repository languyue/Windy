package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.CodeChangeBO;
import com.zj.domain.entity.bo.pipeline.RelationDemandBug;
import com.zj.pipeline.entity.dto.CodeChangeDto;
import com.zj.pipeline.entity.dto.CodeChangeResult;
import com.zj.pipeline.service.CodeChangeService;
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
 * @author guyuelan
 * @since 2021/10/15
 */

@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.code-change", targetType = "CODE_CHANGE")
public class CodeChangeRest {

  private final CodeChangeService codeChangeService;

  public CodeChangeRest(CodeChangeService codeChangeService) {
    this.codeChangeService = codeChangeService;
  }

  @ResponseBody
  @GetMapping("/{serviceId}/change/{codeChangeId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<CodeChangeBO> queryCodeChange(@NotNull @PathVariable("codeChangeId") String codeChangeId,
                                                    @NotNull @PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<CodeChangeBO>(ErrorCode.SUCCESS, codeChangeService.getCodeChange(serviceId, codeChangeId));
  }

  @ResponseBody
  @GetMapping("/relations")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<RelationDemandBug>> queryRelationIds(@RequestParam("name") String queryName) {
    return new ResponseMeta<List<RelationDemandBug>>(ErrorCode.SUCCESS, codeChangeService.queryRelationIds(queryName));
  }

  @ResponseBody
  @PostMapping("/change")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<CodeChangeResult> createCodeChange(@NotNull @Validated @RequestBody CodeChangeDto codeChangeDto) {
    return new ResponseMeta<CodeChangeResult>(ErrorCode.SUCCESS, codeChangeService.createCodeChange(codeChangeDto));
  }

  @ResponseBody
  @PutMapping("/{serviceId}/change/{codeChangeId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updateCodeChange(@NotNull @PathVariable("serviceId") String serviceId,
                                                @NotNull @PathVariable("codeChangeId") String codeChangeId,
                                                @NotNull @RequestBody CodeChangeDto codeChangeDto) {
    return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, codeChangeService.updateCodeChange(serviceId, codeChangeId, codeChangeDto));
  }

  @ResponseBody
  @GetMapping("/{serviceId}/changes")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PageSize<CodeChangeBO>> listCodeChanges(@NotNull @PathVariable("serviceId") String serviceId,
                                                              @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                              @RequestParam(value = "size", defaultValue = "10") Integer size,
                                                              @RequestParam(value = "name", defaultValue = "") String name) {
    return new ResponseMeta<PageSize<CodeChangeBO>>(ErrorCode.SUCCESS, codeChangeService.listCodeChanges(serviceId, page, size, name));
  }

  @ResponseBody
  @DeleteMapping("/{serviceId}/change/{codeChangeId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p1")
  public ResponseMeta<CodeChangeResult> deleteCodeChange(@NotNull @PathVariable("serviceId") String serviceId,
                                                @NotNull @PathVariable("codeChangeId") String codeChangeId) {
    return new ResponseMeta<CodeChangeResult>(ErrorCode.SUCCESS, codeChangeService.deleteCodeChange(serviceId, codeChangeId));
  }
}
