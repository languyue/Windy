package com.zj.auth.token;

import com.zj.auth.entity.UserSession;
import lombok.Builder;
import lombok.Data;

/**
 * 当前请求的调用者上下文。
 *
 * @author guyuelan
 */
@Data
@Builder
public class CallerContext {

    /**
     * 登录会话
     */
    private UserSession userSession;

    public static CallerContext of(UserSession userSession) {
        if (userSession == null) {
            return null;
        }
        return CallerContext.builder()
            .userSession(userSession)
            .build();
    }
}
