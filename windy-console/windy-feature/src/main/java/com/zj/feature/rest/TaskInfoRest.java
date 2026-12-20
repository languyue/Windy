package com.zj.feature.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;

import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.PageSize;
import com.zj.domain.entity.bo.feature.TaskInfoBO;
import com.zj.feature.service.TaskInfoService;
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

/**
 * @author guyuelan
 * @since 2022/12/29
 */
@RestController
@RequestMapping("/v1/devops/feature")
@AuditOperation(category = AuditCategory.FEATURE, action = "feature.task", targetType = "TASK")
public class TaskInfoRest {

  private final TaskInfoService taskInfoService;

  public TaskInfoRest(TaskInfoService taskInfoService) {
    this.taskInfoService = taskInfoService;
  }

  @GetMapping("/tasks")
  @RequiresPermission(PermissionPoint.FEATURE_READ)
  public ResponseMeta<PageSize<TaskInfoBO>> getTaskList(@RequestParam(value = "page", defaultValue = "1") Integer page,
                                                        @RequestParam(value = "size", defaultValue = "10") Integer size,
                                                        @RequestParam(value = "name", defaultValue = "") String name,
                                                        @RequestParam(value = "serviceId", required = false) String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskInfoService.getTaskList(name, page, size, serviceId));
  }

  @GetMapping("/{serviceId}/tasks")
  @RequiresPermission(PermissionPoint.FEATURE_READ)
  public ResponseMeta<List<TaskInfoBO>> getAllTaskList(@PathVariable(value = "serviceId") String serviceId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskInfoService.getAllTaskList(serviceId));
  }

  @PostMapping("/task")
  @RequiresPermission(PermissionPoint.FEATURE_WRITE)
  public ResponseMeta<Boolean> createTask(@RequestBody TaskInfoBO taskInfoBO) {
    Boolean result = taskInfoService.createTask(taskInfoBO);
    return new ResponseMeta<>(ErrorCode.SUCCESS, result);
  }

  @PutMapping("/task")
  @RequiresPermission(PermissionPoint.FEATURE_WRITE)
  public ResponseMeta<Boolean> updateTask(@RequestBody TaskInfoBO taskInfoBO) {
    Boolean result = taskInfoService.updateTask(taskInfoBO);
    return new ResponseMeta<>(ErrorCode.SUCCESS, result);
  }

  @DeleteMapping("/task/{taskId}")
  @RequiresPermission(PermissionPoint.FEATURE_WRITE)
  @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> deleteTask(@PathVariable("taskId") String taskId) {
    Boolean result = taskInfoService.deleteTask(taskId);
    return new ResponseMeta<>(ErrorCode.SUCCESS, result);
  }

  @GetMapping("/task/{taskId}")
  @RequiresPermission(PermissionPoint.FEATURE_READ)
  public ResponseMeta<TaskInfoBO> getTaskDetail(@PathVariable("taskId") String taskId) {
    TaskInfoBO taskDetail = taskInfoService.getTaskDetail(taskId);
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskDetail);
  }

  @PostMapping("/task/{taskId}")
  @RequiresPermission(PermissionPoint.FEATURE_EXECUTE)
  @AuditOperation(category = AuditCategory.FEATURE, riskLevel = AuditRiskLevel.HIGH, targetId = "#p0")
  public ResponseMeta<Boolean> startTask(@PathVariable("taskId") String taskId) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, taskInfoService.startTask(taskId));
  }

  @GetMapping("/task/{taskId}/status")
  @RequiresPermission(PermissionPoint.FEATURE_READ)
  public ResponseStatusModel getTaskStatus(@PathVariable("taskId") String taskId) {
    return taskInfoService.getTaskStatus(taskId);
  }
}
