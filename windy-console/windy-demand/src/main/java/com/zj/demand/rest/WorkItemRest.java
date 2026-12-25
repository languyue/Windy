package com.zj.demand.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.demand.entity.BatchWorkItemDeleteDto;
import com.zj.demand.entity.BatchWorkItemStatusDto;
import com.zj.demand.entity.WorkItemCountDto;
import com.zj.demand.entity.WorkItemDto;
import com.zj.demand.entity.WorkItemGroupCountDto;
import com.zj.demand.entity.WorkItemQueryDto;
import com.zj.demand.service.WorkItemService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 个人工作台统一接口：列表、角标、分组计数、批量操作。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops")
@AuditOperation(category = AuditCategory.WORKITEM, action = "workitem.item", targetType = "WORKITEM")
public class WorkItemRest {

    private final WorkItemService workItemService;

    public WorkItemRest(WorkItemService workItemService) {
        this.workItemService = workItemService;
    }

    @GetMapping("/work-items")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<PageSize<WorkItemDto>> getWorkItems(WorkItemQueryDto queryDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workItemService.getWorkItems(queryDto));
    }

    @GetMapping("/work-items/counts")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<WorkItemCountDto> getCounts(@RequestParam("type") String type,
                                                    @RequestParam(value = "spaceId", required = false) String spaceId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workItemService.getCounts(type, spaceId));
    }

    @GetMapping("/work-items/group-counts")
    @RequiresPermission(PermissionPoint.DEMAND_READ)
    public ResponseMeta<List<WorkItemGroupCountDto>> getGroupCounts(WorkItemQueryDto queryDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workItemService.getGroupCounts(queryDto));
    }

    @PutMapping("/work-items/batch/status")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> batchUpdateStatus(@RequestBody BatchWorkItemStatusDto statusDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workItemService.batchUpdateStatus(statusDto));
    }

    @PostMapping("/work-items/batch/delete")
    @RequiresPermission(PermissionPoint.DEMAND_WRITE)
    @AuditOperation(category = AuditCategory.WORKITEM, riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> batchDelete(@RequestBody BatchWorkItemDeleteDto deleteDto) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, workItemService.batchDelete(deleteDto));
    }
}
