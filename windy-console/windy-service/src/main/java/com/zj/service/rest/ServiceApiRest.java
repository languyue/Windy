package com.zj.service.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditIgnore;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.service.GenerateRecordBO;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.ServiceApiBO;
import com.zj.domain.entity.bo.service.ServiceGenerateBO;
import com.zj.domain.entity.vo.Create;
import com.zj.domain.entity.vo.Update;
import com.zj.service.entity.*;
import com.zj.service.service.ApiService;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * @author guyuelan
 * @since 2023/8/8
 */
@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.SERVICE, action = "service.api", targetType = "SERVICE_API")
public class ServiceApiRest {

  private final ApiService apiService;

  public ServiceApiRest(ApiService apiService) {
    this.apiService = apiService;
  }

  @GetMapping("/service/resources/{apiId}")
  @RequiresPermission(PermissionPoint.SERVICE_READ)
  public ResponseMeta<ServiceApiBO> getServiceApi(@PathVariable("apiId") String apiId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.getServiceApi(apiId));
  }

  @GetMapping("/service/{serviceId}/resources")
  @RequiresPermission(PermissionPoint.SERVICE_READ)
  public ResponseMeta<List<ServiceApiBO>> getServiceApis(@PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.getServiceApis(serviceId));
  }

  @PostMapping("/service/resources")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  public ResponseMeta<Boolean> createServiceApi(@Validated(Create.class) @RequestBody ApiModel apiModel) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.createServiceApi(apiModel));
  }

  @PostMapping("/service/resource/templates")
  @RequiresPermission(PermissionPoint.SERVICE_READ)
  @AuditIgnore
  public ResponseMeta<List<ExecuteTemplateDto>> apiGenerateTemplate(@RequestBody GenerateTemplate generateTemplate) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.apiGenerateTemplate(generateTemplate));
  }

  @PutMapping("/service/resources")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  public ResponseMeta<Boolean> updateServiceApi(@Validated(Update.class) @RequestBody ApiModel apiModel) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.updateServiceApi(apiModel));
  }

  @DeleteMapping("/service/resources/{apiId}")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  @AuditOperation(category = AuditCategory.SERVICE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteServiceApi(@PathVariable("apiId") String apiId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.deleteServiceApi(apiId));
  }

  @DeleteMapping("/service/resources")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  @AuditOperation(category = AuditCategory.SERVICE, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<Boolean> batchDeleteApi(@RequestParam("apis") List<String> apis) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.batchDeleteApi(apis));
  }

  @PostMapping("/service/resources/generate")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  public ResponseMeta<Boolean> generateServiceApi(@RequestBody GeneratePackageDto generatePackageDto) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.generateServiceApi(generatePackageDto));
  }

  @GetMapping("/service/{serviceId}/generate")
  @RequiresPermission(PermissionPoint.SERVICE_READ)
  public ResponseMeta<ServiceGenerateBO> getGenerateParams(@PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.getGenerateParams(serviceId));
  }

  @GetMapping("/service/{serviceId}/generate/log")
  @RequiresPermission(PermissionPoint.SERVICE_READ)
  public ResponseMeta<List<GenerateRecordBO>> getLatestGenerateLog(@PathVariable("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.getLatestGenerateLog(serviceId));
  }

  @PostMapping(value = "/service/api/import")
  @RequiresPermission(PermissionPoint.SERVICE_WRITE)
  @AuditOperation(category = AuditCategory.SERVICE, riskLevel = AuditRiskLevel.HIGH)
  public ResponseMeta<ImportApiResult> importAPIFile(@RequestPart("file") MultipartFile file,
                                                     @RequestPart("type") String fileType,
                                                     @RequestPart("serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, apiService.importApiFile(file, fileType, serviceId));
  }
}
