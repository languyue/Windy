package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.PipelineServiceBindingBO;
import com.zj.pipeline.entity.dto.PipelineBindingDto;
import com.zj.pipeline.service.PipelineBindingService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import javax.validation.constraints.NotNull;
import java.util.List;

/**
 * 服务阶段流水线绑定。
 *
 * @author guyuelan
 */
@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.binding", targetType = "PIPELINE_BINDING")
public class PipelineBindingRest {

  private final PipelineBindingService bindingService;

  public PipelineBindingRest(PipelineBindingService bindingService) {
    this.bindingService = bindingService;
  }

  @ResponseBody
  @GetMapping("/{serviceId}/bindings")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PipelineServiceBindingBO>> getServiceBindings(
      @NotNull @PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, bindingService.getServiceBindings(serviceId));
  }

  @ResponseBody
  @PutMapping("/{serviceId}/binding")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> saveBinding(@NotNull @PathVariable("serviceId") String serviceId,
      @Validated @NotNull @RequestBody PipelineBindingDto bindingDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, bindingService.saveBinding(serviceId, bindingDto));
  }
}
