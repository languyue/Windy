package com.zj.auth.rest;

import com.zj.auth.service.ApiTokenService;
import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.auth.ApiTokenView;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员 API Token 治理接口：查询全员 token、吊销异常 token、删除令牌记录。
 *
 * <p>仅允许 Web 会话访问（见 {@code AuthPaths.WEB_SESSION_ONLY_APIS}），
 * 避免 API Token 自我管理或自我增殖。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/admin/api-tokens")
public class AdminApiTokenRest {

    private final ApiTokenService apiTokenService;

    public AdminApiTokenRest(ApiTokenService apiTokenService) {
        this.apiTokenService = apiTokenService;
    }

    @GetMapping
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.admin-list",
        targetType = "API_TOKEN", riskLevel = AuditRiskLevel.LOW)
    public ResponseMeta<List<ApiTokenView>> getAllTokens(
        @RequestParam(value = "userId", required = false) String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.getAllTokens(userId));
    }

    @DeleteMapping("/{tokenId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @DigestEvent(module = Module.AUTH, event = "auth.token.admin.revoke")
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.admin-revoke",
        targetType = "API_TOKEN", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> revokeToken(@PathVariable("tokenId") String tokenId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.revokeTokenAsAdmin(tokenId));
    }

    @DeleteMapping("/{tokenId}/record")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    @DigestEvent(module = Module.AUTH, event = "auth.token.admin.delete")
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.admin-delete",
        targetType = "API_TOKEN", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> deleteToken(@PathVariable("tokenId") String tokenId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.deleteTokenAsAdmin(tokenId));
    }
}
