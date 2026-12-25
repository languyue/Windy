package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.interaction.git.GitAccessInfo;
import com.zj.contract.interaction.metric.MetricThresholdView;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.pipeline.SystemConfigBO;
import com.zj.domain.entity.vo.DefaultPipelineVo;
import com.zj.domain.entity.vo.ImageRepositoryVo;
import com.zj.domain.entity.vo.GenerateMavenConfigDto;
import com.zj.pipeline.entity.dto.MavenConfigProbeResult;
import com.zj.pipeline.service.SystemConfigService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RequestMapping("/v1/devops/pipeline")
@RestController
@AuditOperation(category = AuditCategory.SYSTEM, action = "system.config", targetType = "SYSTEM_CONFIG")
public class SystemConfigRest {

  private final SystemConfigService systemConfigService;

  public SystemConfigRest(SystemConfigService systemConfigService) {
    this.systemConfigService = systemConfigService;
  }

  @ResponseBody
  @GetMapping("/system/configs")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<List<SystemConfigBO>> listSystemConfigs() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.listSystemConfigs());
  }

  @ResponseBody
  @PostMapping("/system/configs")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  public ResponseMeta<String> createSystemConfig(@RequestBody SystemConfigBO config) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.createSystemConfig(config));
  }

  @ResponseBody
  @PutMapping("/system/config")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  public ResponseMeta<Boolean> updateSystemConfig(@RequestBody SystemConfigBO config) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.updateSystemConfig(config));
  }

  @ResponseBody
  @DeleteMapping("/system/config/{configId}")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  @AuditOperation(category = AuditCategory.SYSTEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteSystemConfig(@PathVariable("configId") String configId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.deleteSystemConfig(configId));
  }

  @ResponseBody
  @GetMapping("/system/config/{configId}")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<SystemConfigBO> getSystemConfig(@PathVariable("configId") String configId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getSystemConfig(configId));
  }

  @ResponseBody
  @GetMapping("/system/config/git")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<GitAccessInfo> getGitConfig() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getGitConfig());
  }

  @ResponseBody
  @PostMapping("/system/git/push/secret")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  @AuditOperation(category = AuditCategory.SYSTEM, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<String> createPushSecret() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.createPushSecret());
  }

  @ResponseBody
  @PutMapping("/system/config/git")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  @AuditOperation(category = AuditCategory.SYSTEM, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<Boolean> updateGit(@RequestBody GitAccessInfo config) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.updateGitConfig(config));
  }

  @ResponseBody
  @PutMapping("/system/config/maven")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  public ResponseMeta<Boolean> updateMaven(@RequestBody GenerateMavenConfigDto mavenConfig) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.updateMavenConfig(mavenConfig));
  }

  @ResponseBody
  @GetMapping("/system/config/maven")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<GenerateMavenConfigDto> getMavenConfig() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getMavenConfig());
  }

  @ResponseBody
  @PostMapping("/system/config/maven/probe")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  public ResponseMeta<MavenConfigProbeResult> probeMavenConfig(
      @RequestBody GenerateMavenConfigDto mavenConfig) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.probeMavenConfig(mavenConfig));
  }

  @ResponseBody
  @GetMapping("/system/config/metric-threshold")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<MetricThresholdView> getMetricThreshold() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getMetricThreshold());
  }

  @ResponseBody
  @PutMapping("/system/config/metric-threshold")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  public ResponseMeta<Boolean> updateMetricThreshold(@RequestBody MetricThresholdView metricThreshold) {
    return new ResponseMeta<>(ErrorCode.SUCCESS,
        systemConfigService.updateMetricThreshold(metricThreshold));
  }

  @ResponseBody
  @GetMapping("/system/config/repository")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<ImageRepositoryVo> getRepositoryConfig() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getImageRepository());
  }

  @ResponseBody
  @PutMapping("/system/config/repository")
  @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
  @AuditOperation(category = AuditCategory.SYSTEM, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<Boolean> updateRepository(@RequestBody ImageRepositoryVo repository) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.updateRepository(repository));
  }

  @ResponseBody
  @GetMapping("/system/config/pipe")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<DefaultPipelineVo> getDefaultPipeline() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getDefaultPipeline());
  }

  @ResponseBody
  @GetMapping("/system/monitor")
  @RequiresPermission(PermissionPoint.SYSTEM_READ)
  public ResponseMeta<Object> getMonitorInfo() {
    return new ResponseMeta<>(ErrorCode.SUCCESS, systemConfigService.getSystemMonitor());
  }
}
