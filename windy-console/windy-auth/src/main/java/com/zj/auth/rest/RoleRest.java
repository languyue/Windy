package com.zj.auth.rest;

import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.entity.RoleBind;
import com.zj.auth.service.RoleService;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.auth.RoleBO;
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
public class RoleRest {

    private final RoleService roleService;

    public RoleRest(RoleService roleService) {
        this.roleService = roleService;
    }

    @GetMapping("/roles")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<PageSize<RoleBO>> getRoles(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                   @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.getRoles(page,size));
    }

    @GetMapping("/role/all")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<RoleBO>> getAllRoles() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.getAllRoles());
    }

    @PostMapping("/role/bind")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "role.bind", targetType = "ROLE", targetId = "#p0.relationId", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> bindRole(@RequestBody RoleBind roleBind) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.bindRole(roleBind));
    }

    @PostMapping("/roles")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "role.create", targetType = "ROLE", targetName = "#p0.roleName", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> createRole(@RequestBody RoleBO roleBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.createRole(roleBO));
    }

    @PutMapping("/roles/{roleId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "role.update", targetType = "ROLE", targetId = "#p0", targetName = "#p1.roleName", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> updateRole(@PathVariable("roleId") String roleId, @RequestBody RoleBO roleBO) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.updateRole(roleId, roleBO));
    }

    @DeleteMapping("/roles/{roleId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(action = "role.delete", targetType = "ROLE", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> deleteRole(@PathVariable("roleId") String roleId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.deleteRole(roleId));
    }

    @GetMapping("/roles/{roleId}")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<RoleBO> getRole(@PathVariable("roleId") String roleId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.getRole(roleId));
    }

    @GetMapping("/groups/{groupId}/roles")
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<PageSize<RoleBO>> getGroupRoles(@PathVariable("groupId") String groupId,
                                                        @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                        @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, roleService.getGroupRoles(groupId, page, size));
    }


}
