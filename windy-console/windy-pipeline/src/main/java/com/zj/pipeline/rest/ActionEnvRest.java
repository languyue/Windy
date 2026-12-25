package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.pipeline.entity.dto.ActionEnvRequest;
import com.zj.pipeline.entity.dto.ActionEnvVariableRequest;
import com.zj.pipeline.entity.vo.ActionEnvVO;
import com.zj.pipeline.service.ActionEnvService;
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
 * Action 调用环境与变量管理。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/pipeline/action-envs")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.actionEnv", targetType = "PIPELINE_ACTION_ENV")
public class ActionEnvRest {

  private final ActionEnvService actionEnvService;

  public ActionEnvRest(ActionEnvService actionEnvService) {
    this.actionEnvService = actionEnvService;
  }

  @GetMapping
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<List<ActionEnvVO>> getEnvs() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.getEnvs());
  }

  @GetMapping("/{envId}")
  @RequiresPermission(PermissionPoint.PIPELINE_READ)
  public ResponseMeta<ActionEnvVO> getEnv(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.getEnv(envId));
  }

  @PostMapping
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<String> createEnv(@RequestBody ActionEnvRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.createEnv(request));
  }

  @PutMapping("/{envId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updateEnv(@PathVariable("envId") String envId,
      @RequestBody ActionEnvRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.updateEnv(envId, request));
  }

  @DeleteMapping("/{envId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteEnv(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.deleteEnv(envId));
  }

  @PostMapping("/{envId}/variables")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<String> createVariable(@PathVariable("envId") String envId,
      @RequestBody ActionEnvVariableRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionEnvService.createVariable(envId, request));
  }

  @PutMapping("/{envId}/variables/{variableId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<Boolean> updateVariable(@PathVariable("envId") String envId,
      @PathVariable("variableId") String variableId,
      @RequestBody ActionEnvVariableRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        actionEnvService.updateVariable(envId, variableId, request));
  }

  @DeleteMapping("/{envId}/variables/{variableId}")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  @AuditOperation(category = AuditCategory.PIPELINE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteVariable(@PathVariable("envId") String envId,
      @PathVariable("variableId") String variableId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        actionEnvService.deleteVariable(envId, variableId));
  }
}
