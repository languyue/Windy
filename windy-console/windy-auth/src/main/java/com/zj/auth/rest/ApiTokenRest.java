package com.zj.auth.rest;

import com.zj.auth.service.ApiTokenService;
import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditOperation;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.common.digest.DigestEvent;
import com.zj.common.digest.Module;
import com.zj.contract.interaction.auth.ApiTokenView;
import com.zj.contract.interaction.auth.CreateApiTokenRequest;
import com.zj.contract.interaction.auth.CreateApiTokenResult;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.model.rpc.ResponseMeta;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 用户级 API Token 管理接口，仅能操作本人 token。
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/user/api-tokens")
public class ApiTokenRest {

    private final ApiTokenService apiTokenService;

    public ApiTokenRest(ApiTokenService apiTokenService) {
        this.apiTokenService = apiTokenService;
    }

    @GetMapping
    public ResponseMeta<List<ApiTokenView>> getTokens() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.getTokens());
    }

    @PostMapping
    @DigestEvent(module = Module.AUTH, event = "auth.token.create")
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.create", targetType = "API_TOKEN", targetName = "#p0.tokenName", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<CreateApiTokenResult> createToken(
        @RequestBody CreateApiTokenRequest request) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.createToken(request));
    }

    @DeleteMapping("/{tokenId}")
    @DigestEvent(module = Module.AUTH, event = "auth.token.revoke")
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.revoke", targetType = "API_TOKEN", targetId = "#p0", riskLevel = AuditRiskLevel.MEDIUM)
    public ResponseMeta<Boolean> revokeToken(@PathVariable("tokenId") String tokenId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.revokeToken(tokenId));
    }

    @DeleteMapping("/{tokenId}/record")
    @DigestEvent(module = Module.AUTH, event = "auth.token.delete")
    @AuditOperation(category = AuditCategory.AUTH, action = "auth.token.delete", targetType = "API_TOKEN", targetId = "#p0", riskLevel = AuditRiskLevel.HIGH)
    public ResponseMeta<Boolean> deleteToken(@PathVariable("tokenId") String tokenId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, apiTokenService.deleteToken(tokenId));
    }
}
