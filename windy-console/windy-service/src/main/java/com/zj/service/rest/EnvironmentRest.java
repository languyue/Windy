package com.zj.service.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.event.EnvironmentDeployEvent;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.service.entity.EnvironmentAppVO;
import com.zj.service.entity.EnvironmentCheckRequest;
import com.zj.service.entity.EnvironmentCheckResult;
import com.zj.service.entity.EnvironmentRenewRequest;
import com.zj.service.entity.EnvironmentSaveRequest;
import com.zj.service.entity.EnvironmentStatusRequest;
import com.zj.service.entity.EnvironmentVO;
import com.zj.service.entity.EnvironmentVariableRequest;
import com.zj.service.entity.EnvironmentVariableVO;
import com.zj.service.service.EnvironmentDeployCallbackService;
import com.zj.service.service.EnvironmentService;
import com.zj.service.service.EnvironmentVariableService;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.SERVICE, action = "service.environment", targetType = "ENVIRONMENT")
public class EnvironmentRest {

  private final EnvironmentService environmentService;

  private final EnvironmentVariableService variableService;

  private final EnvironmentDeployCallbackService callbackService;

  public EnvironmentRest(EnvironmentService environmentService,
      EnvironmentVariableService variableService,
      EnvironmentDeployCallbackService callbackService) {
    this.environmentService = environmentService;
    this.variableService = variableService;
    this.callbackService = callbackService;
  }

  @GetMapping("/environments")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<PageSize<EnvironmentVO>> getEnvironments(
      @RequestParam(value = "category", required = false) Integer category,
      @RequestParam(value = "includeArchived", defaultValue = "false") Boolean includeArchived,
      @RequestParam(value = "page", defaultValue = "1") Integer page,
      @RequestParam(value = "size", defaultValue = "10") Integer size,
      @RequestParam(value = "name", defaultValue = "") String name) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        environmentService.getEnvironments(category, includeArchived, page, size, name));
  }

  @GetMapping("/environments/selectable")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<List<EnvironmentVO>> getSelectableEnvs() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.getSelectableEnvs());
  }

  @GetMapping("/environments/unified/all")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<List<EnvironmentVO>> getUnifiedEnvs() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.getUnifiedEnvs());
  }

  @GetMapping("/environments/{envId}")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<EnvironmentVO> getEnvironment(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.getEnvironment(envId));
  }

  @PostMapping("/environments")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> createEnvironment(@RequestBody EnvironmentSaveRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.createEnvironment(request));
  }

  @PutMapping("/environments/{envId}")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> updateEnvironment(@PathVariable("envId") String envId,
      @RequestBody EnvironmentSaveRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        environmentService.updateEnvironment(envId, request));
  }

  @DeleteMapping("/environments/{envId}")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  @AuditOperation(category = AuditCategory.SERVICE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteEnvironment(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.deleteEnvironment(envId));
  }

  @PostMapping("/environments/check")
  @RequiresPermission(PermissionPoint.ENV_READ)
  @AuditIgnore
  public ResponseMeta<EnvironmentCheckResult> checkEnvironment(
      @RequestBody EnvironmentCheckRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.checkEnvironment(request));
  }

  @PutMapping("/environments/{envId}/status")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> updateEnvironmentStatus(@PathVariable("envId") String envId,
      @RequestBody EnvironmentStatusRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        environmentService.updateEnvironmentStatus(envId, request));
  }

  @PostMapping("/environments/{envId}/renew")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> renewEnvironment(@PathVariable("envId") String envId,
      @RequestBody EnvironmentRenewRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.renewEnvironment(envId, request));
  }

  @PostMapping("/environments/{envId}/archive")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> archiveEnvironment(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.archiveEnvironment(envId));
  }

  @PostMapping("/environments/{envId}/retry")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> retryProvision(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.retryProvision(envId));
  }

  @PostMapping("/environments/{envId}/check")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<EnvironmentCheckResult> checkHealth(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.checkHealth(envId));
  }

  @PostMapping("/environments/{envId}/fallback/refresh")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> refreshFallback(@PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.refreshFallback(envId));
  }

  @GetMapping("/environments/{envId}/apps")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<List<EnvironmentAppVO>> getEnvironmentApps(
      @PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, environmentService.getEnvironmentApps(envId));
  }

  @GetMapping("/environments/{envId}/variables")
  @RequiresPermission(PermissionPoint.ENV_READ)
  public ResponseMeta<List<EnvironmentVariableVO>> listVariables(
      @PathVariable("envId") String envId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, variableService.listVariables(envId));
  }

  @PostMapping("/environments/{envId}/variables")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> createVariable(@PathVariable("envId") String envId,
      @RequestBody EnvironmentVariableRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, variableService.createVariable(envId, request));
  }

  @PutMapping("/environments/{envId}/variables/{variableId}")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> updateVariable(@PathVariable("envId") String envId,
      @PathVariable("variableId") String variableId,
      @RequestBody EnvironmentVariableRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        variableService.updateVariable(envId, variableId, request));
  }

  @DeleteMapping("/environments/{envId}/variables/{variableId}")
  @RequiresPermission(PermissionPoint.ENV_WRITE)
  public ResponseMeta<Boolean> deleteVariable(@PathVariable("envId") String envId,
      @PathVariable("variableId") String variableId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        variableService.deleteVariable(envId, variableId));
  }

  @PostMapping("/environments/deploy-callback")
  @AuditIgnore
  public ResponseMeta<Boolean> deployCallback(@RequestBody EnvironmentDeployEvent event) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, callbackService.handle(event));
  }
}
