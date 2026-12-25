package com.zj.auth.rest;

import com.zj.auth.service.PasswordResetRequestService;
import com.zj.auth.service.ReauthService;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.auth.PasswordResetRequestHandleRequest;
import com.zj.contract.interaction.auth.PasswordResetRequestView;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 忘记密码找回申请的管理端接口。
 *
 * <p>办结与取消均属于敏感操作，需要二次确认登录密码，且仅允许 Web 会话访问。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/password-reset-requests")
public class PasswordResetRequestRest {

    private final PasswordResetRequestService passwordResetRequestService;

    private final ReauthService reauthService;

    public PasswordResetRequestRest(PasswordResetRequestService passwordResetRequestService,
        ReauthService reauthService) {
        this.passwordResetRequestService = passwordResetRequestService;
        this.reauthService = reauthService;
    }

    @GetMapping
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<PasswordResetRequestView>> list(
        @RequestParam(value = "status", required = false) Integer status) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            passwordResetRequestService.listRequests(status));
    }

    @PostMapping("/{requestId}/complete")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<ResetPasswordResult> complete(
        @PathVariable("requestId") String requestId,
        @RequestBody(required = false) PasswordResetRequestHandleRequest request) {
        reauthService.requireReauth();
        String remark = request == null ? null : request.getRemark();
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            passwordResetRequestService.complete(requestId, remark));
    }

    @PostMapping("/{requestId}/cancel")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> cancel(@PathVariable("requestId") String requestId,
        @RequestBody(required = false) PasswordResetRequestHandleRequest request) {
        reauthService.requireReauth();
        String remark = request == null ? null : request.getRemark();
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            passwordResetRequestService.cancel(requestId, remark));
    }
}
