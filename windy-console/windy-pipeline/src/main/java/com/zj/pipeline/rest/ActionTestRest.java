package com.zj.pipeline.rest;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.pipeline.entity.dto.ActionTestRequest;
import com.zj.pipeline.entity.dto.ActionTestResult;
import com.zj.pipeline.service.ActionTestService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Action 连接测试接口：由服务端使用调用环境真实发起一次请求。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/pipeline")
@AuditOperation(category = AuditCategory.PIPELINE, action = "pipeline.actionTest", targetType = "PIPELINE_ACTION")
public class ActionTestRest {

  private final ActionTestService actionTestService;

  public ActionTestRest(ActionTestService actionTestService) {
    this.actionTestService = actionTestService;
  }

  @PostMapping("/action-test")
  @RequiresPermission(PermissionPoint.PIPELINE_WRITE)
  public ResponseMeta<ActionTestResult> testAction(@RequestBody ActionTestRequest request) {
    return new ResponseMeta<>(ErrorCode.SUCCESS, actionTestService.testAction(request));
  }
}
