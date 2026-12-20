package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.demand.entity.WorkTaskDto;
import com.zj.demand.service.WorkTaskService;
import com.zj.domain.entity.bo.demand.WorkTaskBO;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.vo.Create;
import com.zj.domain.entity.vo.Update;
import org.springframework.validation.annotation.Validated;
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
@RequestMapping("/v1/devops/work")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.task", targetType = "WORK_TASK")
public class WorkTaskRest {
    private final WorkTaskService workTaskService;

    public WorkTaskRest(WorkTaskService workTaskService) {
        this.workTaskService = workTaskService;
    }

    @PostMapping("/tasks")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<WorkTaskBO> createWorkTask(@Validated(Create.class) @RequestBody WorkTaskDto workTaskDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.createWorkTask(workTaskDto));
    }

    @PutMapping("/task")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    public ResponseMeta<Boolean> updateWorkTask(@Validated(Update.class) @RequestBody WorkTaskDto workTaskDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.updateWorkTask(workTaskDto));
    }

    @GetMapping("/tasks")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<PageSize<WorkTaskBO>> getWorkTaskPage(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                              @RequestParam(value = "size", defaultValue = "10") Integer size,
                                                              @RequestParam(value = "name", required = false) String name,
                                                              @RequestParam(value = "status", required = false) Integer status) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.getWorkTaskPage(page, size, name, status));
    }

    @GetMapping("/tasks/{taskId}")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<WorkTaskBO> getWorkTask(@PathVariable("taskId") String taskId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.getWorkTask(taskId));
    }

    @GetMapping("/task/statuses")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<BusinessStatusBO>> getWorkTaskStatuses() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.getWorkTaskStatuses());
    }

    @DeleteMapping("/tasks/{taskId}")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteWorkTask(@PathVariable("taskId") String taskId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workTaskService.deleteWorkTask(taskId));
    }
}
