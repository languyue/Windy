package com.zj.auth.service;

import com.zj.auth.audit.AuditService;
import com.zj.auth.audit.ClientRequestInfo;
import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.Objects;
import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 敏感操作二次确认：要求请求头携带当前用户的登录密码。
 *
 * <p>未携带密码时根据账号是否设置本地密码返回「需要二次确认」或「不支持二次确认」，
 * 携带密码时与库中密码摘要比对，错误则拒绝操作。</p>
 *
 * @author guyuelan
 */
@Service
public class ReauthService {

    private final IUserQueryRepository userRepository;

    private final PasswordPolicyService passwordPolicyService;

    public ReauthService(IUserQueryRepository userRepository,
        PasswordPolicyService passwordPolicyService) {
        this.userRepository = userRepository;
        this.passwordPolicyService = passwordPolicyService;
    }

    /**
     * 校验当前请求已完成敏感操作二次确认，未通过时抛出对应的业务异常
     */
    public void requireReauth() {
        UserSession session = AuditService.currentUserSession();
        if (Objects.isNull(session) || StringUtils.isBlank(session.getUserId())) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        UserBO user = userRepository.getUserByUserId(session.getUserId());
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        if (StringUtils.isBlank(user.getPassword())) {
            throw new ApiException(ErrorCode.REAUTH_NOT_SUPPORTED);
        }
        HttpServletRequest request = ClientRequestInfo.currentRequest();
        String rawPassword = Objects.isNull(request) ? null
            : request.getHeader(Constants.REAUTH_PASSWORD_HEADER);
        if (StringUtils.isBlank(rawPassword)) {
            throw new ApiException(ErrorCode.REAUTH_REQUIRED);
        }
        if (!passwordPolicyService.passwordMatches(rawPassword, user.getPassword())) {
            throw new ApiException(ErrorCode.REAUTH_PASSWORD_ERROR);
        }
    }
}
