package com.zj.service.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.service.BuildToolBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.entity.vo.Create;
import com.zj.domain.entity.vo.Update;
import com.zj.service.entity.ServiceDto;
import com.zj.service.entity.ServiceMemberDto;
import com.zj.service.entity.ServiceStaticsDto;
import com.zj.service.entity.SystemBuildDto;
import com.zj.service.entity.SystemVersion;
import com.zj.service.service.MicroserviceService;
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

import java.util.List;

@RequestMapping("/v1/devops")
@RestController
@AuditOperation(category = AuditCategory.SERVICE, action = "service.microservice", targetType = "MICROSERVICE")
public class MicroserviceRest {

    private final MicroserviceService microservice;

    public MicroserviceRest(MicroserviceService microservice) {
        this.microservice = microservice;
    }

    @ResponseBody
    @GetMapping("/system/version")
    public ResponseMeta<SystemVersion> getSystemVersion() {
        return new ResponseMeta<SystemVersion>(ErrorCode.SUCCESS, microservice.getSystemVersion());
    }

    @ResponseBody
    @GetMapping("/services/list")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<List<MicroserviceBO>> getServicesByIds(@RequestParam("serviceIds") String serviceIds) {
        return new ResponseMeta<List<MicroserviceBO>>(ErrorCode.SUCCESS, microservice.getServicesByIds(serviceIds));
    }

    @ResponseBody
    @GetMapping("/services")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<List<MicroserviceBO>> queryServices() {
        return new ResponseMeta<List<MicroserviceBO>>(ErrorCode.SUCCESS, microservice.getServices());
    }

    @ResponseBody
    @GetMapping("/services/page")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<PageSize<ServiceDto>> queryPageServices(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                                @RequestParam(value = "size", defaultValue = "10") Integer size, @RequestParam(value = "name", defaultValue = "") String name) {
        return new ResponseMeta<PageSize<ServiceDto>>(ErrorCode.SUCCESS, microservice.getServices(page, size, name));
    }

    @GetMapping("/service/{serviceId}/detail")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<MicroserviceBO> queryServiceDetail(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<MicroserviceBO>(ErrorCode.SUCCESS, microservice.queryServiceDetail(serviceId));
    }

    @GetMapping("/services/{serviceId}/statics")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<ServiceStaticsDto> queryServiceStatics(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<ServiceStaticsDto>(ErrorCode.SUCCESS, microservice.getServiceStatics(serviceId));
    }

    @GetMapping("/services/{serviceId}/members")
    @RequiresPermission(PermissionPoint.SERVICE_READ)
    public ResponseMeta<List<UserBO>> queryServiceMembers(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<List<UserBO>>(ErrorCode.SUCCESS, microservice.queryServiceMembers(serviceId));
    }

    @PostMapping("/services/{serviceId}/members")
    @RequiresPermission(PermissionPoint.SERVICE_WRITE)
    public ResponseMeta<Boolean> addServiceMember(@RequestBody ServiceMemberDto serviceMemberDto) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.addServiceMember(serviceMemberDto));
    }

    @DeleteMapping("/services/{serviceId}/members/{userId}")
    @RequiresPermission(PermissionPoint.SERVICE_WRITE)
    public ResponseMeta<Boolean> deleteServiceMember(@PathVariable("serviceId") String serviceId,
                                                  @PathVariable("userId") String userId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.deleteServiceMember(serviceId, userId));
    }

    @ResponseBody
    @PostMapping("/services")
    @RequiresPermission(PermissionPoint.SERVICE_WRITE)
    public ResponseMeta<String> createService(@Validated(Create.class) @RequestBody ServiceDto serviceDto) {
        return new ResponseMeta<String>(ErrorCode.SUCCESS, microservice.createService(serviceDto));
    }

    @ResponseBody
    @PutMapping("/services")
    @RequiresPermission(PermissionPoint.SERVICE_WRITE)
    public ResponseMeta<String> updateService(@RequestBody ServiceDto update) {
        return new ResponseMeta<String>(ErrorCode.SUCCESS, microservice.updateService(update));
    }

    @ResponseBody
    @DeleteMapping("/service/{serviceId}")
    @RequiresPermission(PermissionPoint.SERVICE_WRITE)
    @AuditOperation(category = AuditCategory.SERVICE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteService(@PathVariable("serviceId") String serviceId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.deleteService(serviceId));
    }

    @GetMapping(value = "/system/build/versions")
    @RequiresPermission(PermissionPoint.SYSTEM_READ)
    public ResponseMeta<List<BuildToolBO>> getToolVersions() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, microservice.getToolVersions());
    }
    @ResponseBody
    @PostMapping("/system/builds")
    @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
    @AuditOperation(category = AuditCategory.SYSTEM, action = "system.build-tool.create", targetType = "BUILD_TOOL", targetName = "#p0")
    public ResponseMeta<Boolean> createBuildTool(@Validated(Create.class) @RequestBody SystemBuildDto systemBuildDto) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.createBuildTool(systemBuildDto));
    }

    @ResponseBody
    @PutMapping("/system/build")
    @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
    @AuditOperation(category = AuditCategory.SYSTEM, action = "system.build-tool.update", targetType = "BUILD_TOOL", targetName = "#p0")
    public ResponseMeta<Boolean> updateBuildTool(@Validated(Update.class) @RequestBody SystemBuildDto systemBuildDto) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.updateBuildTool(systemBuildDto));
    }

    @ResponseBody
    @DeleteMapping("/system/builds/{toolId}")
    @RequiresPermission(PermissionPoint.SYSTEM_WRITE)
    @AuditOperation(category = AuditCategory.SYSTEM, action = "system.build-tool.delete", targetType = "BUILD_TOOL", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> deleteBuildTool(@PathVariable("toolId") String toolId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS, microservice.deleteBuildTool(toolId));
    }
}
