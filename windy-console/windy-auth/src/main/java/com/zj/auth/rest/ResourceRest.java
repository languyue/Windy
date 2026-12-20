package com.zj.auth.rest;

import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.entity.ResourceBind;
import com.zj.auth.service.ResourceService;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.auth.ResourceBO;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops")
public class ResourceRest {

    private final ResourceService resourceService;

    public ResourceRest(ResourceService resourceService) {
        this.resourceService = resourceService;
    }

    @GetMapping("/resources")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<PageSize<ResourceBO>> getResources(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                           @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getResources(page,size));
    }

    @GetMapping("/auth/menus")
    public ResponseMeta<List<ResourceBO>> getUserMenuList() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getUserMenuList());
    }

    @GetMapping("/user/resources")
    public ResponseMeta<List<ResourceBO>> getCurrentUserResources() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getCurrentUserResources());
    }

    @GetMapping("/resource/all")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<ResourceBO>> getAllResources() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getAllResources());
    }
    
    @PostMapping("/resources")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "resource.create", targetType = "RESOURCE", targetName = "#p0.resourceName", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> createResource(@RequestBody ResourceBO resourceBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.createResource(resourceBO));
    }

    @GetMapping("/roles/{roleId}/resources")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<ResourceBO>> getRoleResources(@PathVariable("roleId") String roleId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getRoleResources(roleId));
    }

    @PostMapping("/resource/bind")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "resource.bind", targetType = "RESOURCE", targetId = "#p0.relationId", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> resourceBind(@RequestBody ResourceBind resourceBind) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.resourceBind(resourceBind));
    }

    @PutMapping("/resources/{resourceId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "resource.update", targetType = "RESOURCE", targetId = "#p0", targetName = "#p1.resourceName", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> updateResource(@PathVariable("resourceId") String resourceId, @RequestBody ResourceBO resourceBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.updateResource(resourceId, resourceBO));
    }

    @DeleteMapping("/resources/{resourceId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "resource.delete", targetType = "RESOURCE", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> deleteResource(@PathVariable("resourceId") String resourceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.deleteResource(resourceId));
    }

    @GetMapping("/resources/{resourceId}")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<ResourceBO> getResource(@PathVariable("resourceId") String resourceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, resourceService.getResource(resourceId));
    }

}
