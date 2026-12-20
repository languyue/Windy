package com.zj.auth.rest;

import com.zj.auth.service.UserIdentityService;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.auth.UserIdentityBindRequest;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserIdentityBO;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员维护用户外部身份绑定关系。
 *
 * <p>SSO 默认采用手动绑定模式，需要管理员在此预先建立外部身份与平台用户的关联。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/users/{userId}/identities")
public class UserIdentityRest {

    private final UserIdentityService userIdentityService;

    public UserIdentityRest(UserIdentityService userIdentityService) {
        this.userIdentityService = userIdentityService;
    }

    @GetMapping
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<UserIdentityBO>> listIdentities(
        @PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userIdentityService.listIdentities(userId));
    }

    @PostMapping
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> bindIdentity(@PathVariable("userId") String userId,
        @RequestBody UserIdentityBindRequest request) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userIdentityService.bindIdentity(userId, request));
    }

    @DeleteMapping
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> unbindIdentity(@PathVariable("userId") String userId,
        @RequestParam("providerId") String providerId,
        @RequestParam("externalId") String externalId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userIdentityService.unbindIdentity(userId, providerId, externalId));
    }
}
