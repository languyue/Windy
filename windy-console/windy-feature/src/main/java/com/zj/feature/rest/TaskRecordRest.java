package com.zj.feature.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.feature.entity.HistoryNodeDto;
import com.zj.feature.service.TaskRecordService;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/v1/devops/feature")
@AuditOperation(category = AuditCategory.FEATURE, action = "feature.task-record", targetType = "TASK_RECORD")
public class TaskRecordRest {
    private final TaskRecordService taskRecordService;

    public TaskRecordRest(TaskRecordService taskRecordService) {
        this.taskRecordService = taskRecordService;
    }

    @GetMapping("/task/records")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<PageSize<TaskRecordBO>> getTaskRecordList(
            @RequestParam(value = "page", defaultValue = "1") Integer page,
            @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, taskRecordService.getTaskRecordPage(page, size));
    }

    @GetMapping("/task/record/{recordId}")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<TaskRecordBO> getTaskRecordDetail(@PathVariable("recordId") String recordId) {
        return new ResponseMeta<TaskRecordBO>(ErrorCode.SUCCESS,
                taskRecordService.getTaskRecord(recordId));
    }

    @GetMapping("/task/{triggerId}/record")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<TaskRecordBO> getTaskRecordByTrigger(@PathVariable("triggerId") String triggerId) {
        return new ResponseMeta<TaskRecordBO>(ErrorCode.SUCCESS, taskRecordService.getTaskRecordByTrigger(triggerId));
    }

    @GetMapping("/task/{triggerId}/records")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<PageSize<TaskRecordBO>> getTriggerTaskRecords(@PathVariable("triggerId") String triggerId,
                                                                      @RequestParam(value = "page", defaultValue = "1") Integer page,
                                                                      @RequestParam(value = "size", defaultValue = "10") Integer size) {
        return new ResponseMeta<PageSize<TaskRecordBO>>(ErrorCode.SUCCESS,
                taskRecordService.getTriggerTaskRecords(triggerId, page, size));
    }

    @GetMapping("/task/records/{recordId}/histories")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<List<FeatureHistoryBO>> getTaskFeatureHistories(
            @PathVariable("recordId") String recordId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, taskRecordService.getTaskFeatureHistories(recordId));
    }

    @GetMapping("/task/records/{recordId}/history/tree")
    @RequiresPermission(PermissionPoint.FEATURE_READ)
    public ResponseMeta<List<HistoryNodeDto>> getTaskFeatureHistoryTree(
            @PathVariable("recordId") String recordId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, taskRecordService.getTaskFeatureHistoryTree(recordId));
    }

    @DeleteMapping("/task/record/{recordId}")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> deleteTaskRecord(@PathVariable("recordId") String recordId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, taskRecordService.deleteTaskRecord(recordId));
    }

    /**
     * 批量删除任务历史记录（task_record），级联清理关联的 feature_history 与 execute_record
     */
    @DeleteMapping("/task/records")
    @RequiresPermission(PermissionPoint.FEATURE_WRITE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> batchDeleteTaskRecords(@RequestBody List<String> recordIds) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
                taskRecordService.batchDeleteTaskRecords(recordIds));
    }

    @PutMapping("/task/stop/{recordId}")
    @RequiresPermission(PermissionPoint.FEATURE_EXECUTE)
    @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
    public ResponseMeta<Boolean> stopTaskRecord(
            @PathVariable("recordId") String recordId) {
        return new ResponseMeta<Boolean>(ErrorCode.SUCCESS,
                taskRecordService.stopTaskRecord(recordId));
    }
}
