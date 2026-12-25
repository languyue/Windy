package com.zj.auth.service;

import com.zj.auth.entity.UserSession;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * 从安全上下文读取当前调用者，支持 Web 会话与 API Token。
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class WindyAuthService implements IAuthService {

    @Override
    public String getCurrentUserId() {
        UserSession userSession = getUserSession();
        if (Objects.isNull(userSession)) {
            return null;
        }
        return userSession.getUserId();
    }

    private UserSession getUserSession() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (Objects.isNull(authentication) || !(authentication.getPrincipal() instanceof UserSession)) {
            return null;
        }
        return (UserSession) authentication.getPrincipal();
    }

    @Override
    public UserDetail getUserDetail() {
        UserSession userSession = getUserSession();
        if (Objects.isNull(userSession)) {
            log.info("user session is invalid, can not get user detail");
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        return UserDetail.builder()
                .userId(userSession.getUserId())
                .userName(userSession.getUsername())
                .nickName(userSession.getUserBO().getNickName())
                .groupId(userSession.getUserBO().getGroupId())
                .build();
    }
}
