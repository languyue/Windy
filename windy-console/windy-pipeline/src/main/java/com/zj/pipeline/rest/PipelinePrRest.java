package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.PipelinePrBO;
import com.zj.pipeline.entity.dto.PrCreateDto;
import com.zj.pipeline.service.PrService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * PR发布接口。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/pipeline")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.pr", targetType = "PIPELINE_PR")
public class PipelinePrRest {

  private final PrService prService;

  public PipelinePrRest(PrService prService) {
    this.prService = prService;
  }

  @ResponseBody
  @PostMapping("/pr")
  @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
  public ResponseMeta<PipelinePrBO> createPr(@Validated @RequestBody PrCreateDto prCreateDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.createPr(prCreateDto));
  }

  @ResponseBody
  @GetMapping("/pr/{prId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<PipelinePrBO> getPr(@PathVariable("prId") String prId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.getPr(prId));
  }

  @ResponseBody
  @GetMapping("/prs/{serviceId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<PipelinePrBO>> listPrs(@PathVariable("serviceId") String serviceId,
      @RequestParam(value = "state", required = false) String state) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.listPrs(serviceId, state));
  }

  @ResponseBody
  @PostMapping("/pr/{prId}/sync")
  @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
  public ResponseMeta<PipelinePrBO> syncPr(@PathVariable("prId") String prId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.syncPr(prId));
  }

  @ResponseBody
  @PostMapping("/pr/{prId}/close")
  @RequiresPermission(PermissionPoint.PIPELINE_EXECUTE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<PipelinePrBO> closePr(@PathVariable("prId") String prId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, prService.closePr(prId));
  }
}
