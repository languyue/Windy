package com.zj.auth.rest;

import com.zj.auth.service.ReauthService;
import com.zj.auth.service.UserSessionService;
import com.zj.common.permission.PermissionPoint;
import com.zj.common.permission.RequiresPermission;
import com.zj.contract.interaction.auth.UserSessionView;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import java.util.List;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理员强制下线接口：查看并吊销指定用户的登录会话。
 *
 * <p>强制下线属于敏感操作，需要二次确认管理员登录密码，且仅允许 Web 会话访问。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/users/{userId}/sessions")
public class AdminUserSessionRest {

    private final UserSessionService userSessionService;

    private final ReauthService reauthService;

    public AdminUserSessionRest(UserSessionService userSessionService,
        ReauthService reauthService) {
        this.userSessionService = userSessionService;
        this.reauthService = reauthService;
    }

    @GetMapping
    @RequiresPermission(PermissionPoint.AUTH_READ)
    public ResponseMeta<List<UserSessionView>> listSessions(
        @PathVariable("userId") String userId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userSessionService.listUserSessions(userId));
    }

    @DeleteMapping("/{sessionId}")
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> revokeSession(@PathVariable("userId") String userId,
        @PathVariable("sessionId") String sessionId) {
        reauthService.requireReauth();
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userSessionService.revokeUserSession(userId, sessionId));
    }

    @DeleteMapping
    @RequiresPermission(PermissionPoint.AUTH_WRITE)
    public ResponseMeta<Boolean> revokeAllSessions(@PathVariable("userId") String userId) {
        reauthService.requireReauth();
        return new ResponseMeta<>(ErrorCode.SUCCESS,
            userSessionService.revokeAllUserSessions(userId));
    }
}
