package com.zj.auth.rest;

import com.zj.auth.service.UserSessionService;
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
 * 当前用户的多端登录会话管理。
 *
 * <p>仅允许 Web 会话访问（见 {@code AuthPaths.WEB_SESSION_ONLY_APIS}），
 * API Token 不得查看或吊销登录会话。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/user/sessions")
public class UserSessionRest {

    private final UserSessionService userSessionService;

    public UserSessionRest(UserSessionService userSessionService) {
        this.userSessionService = userSessionService;
    }

    /**
     * 列出当前用户全部有效会话
     */
    @GetMapping
    public ResponseMeta<List<UserSessionView>> listSessions() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userSessionService.listSessions());
    }

    /**
     * 吊销指定的单个会话
     */
    @DeleteMapping("/{sessionId}")
    public ResponseMeta<Boolean> revokeSession(@PathVariable("sessionId") String sessionId) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userSessionService.revokeSession(sessionId));
    }

    /**
     * 全端下线：吊销当前用户的全部会话
     */
    @DeleteMapping
    public ResponseMeta<Boolean> revokeAllSessions() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, userSessionService.revokeAllSessions());
    }
}
