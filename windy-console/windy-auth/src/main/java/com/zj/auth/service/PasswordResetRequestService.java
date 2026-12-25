package com.zj.auth.service;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.audit.ClientRequestInfo;
import com.zj.auth.cache.CacheClient;
import com.zj.contract.interaction.auth.ForgotPasswordRequest;
import com.zj.contract.interaction.auth.ForgotPasswordResult;
import com.zj.contract.interaction.auth.IAuthService;
import com.zj.contract.interaction.auth.PasswordResetRequestView;
import com.zj.contract.interaction.auth.ResetPasswordResult;
import com.zj.contract.interaction.auth.UserDetail;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.PasswordResetRequestBO;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.repository.auth.IPasswordResetRequestRepository;
import com.zj.domain.repository.auth.IUserQueryRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import javax.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 忘记密码自助找回申请流。
 *
 * <p>匿名用户提交找回申请时无论账号是否存在都返回统一提示，避免账号枚举；
 * 同一用户名/来源 IP 60 秒内只允许提交一次。管理员在控制台查看待处理申请，
 * 办结时生成一次性临时密码并返回临时密码过期时间。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Service
public class PasswordResetRequestService {

    private static final String LIMIT_USER_KEY_PREFIX = "password_reset:limit:user:";

    private static final String LIMIT_IP_KEY_PREFIX = "password_reset:limit:ip:";

    private static final long LIMIT_SECONDS = 60L;

    private static final int STATUS_PENDING = 0;

    private static final int STATUS_COMPLETED = 1;

    private static final int STATUS_CANCELLED = 2;

    private static final String SUBMITTED_MESSAGE = "如账号存在，已提交管理员处理，请等待管理员联系或重置密码";

    private static final String TARGET_USER = "USER";

    private final IPasswordResetRequestRepository requestRepository;

    private final IUserQueryRepository userRepository;

    private final UserService userService;

    private final CacheClient cacheClient;

    private final AuditService auditService;

    private final IAuthService authService;

    public PasswordResetRequestService(IPasswordResetRequestRepository requestRepository,
        IUserQueryRepository userRepository, UserService userService, CacheClient cacheClient,
        AuditService auditService, IAuthService authService) {
        this.requestRepository = requestRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.cacheClient = cacheClient;
        this.auditService = auditService;
        this.authService = authService;
    }

    /**
     * 提交忘记密码找回申请，统一响应避免暴露账号是否存在
     */
    public ForgotPasswordResult forgotPassword(ForgotPasswordRequest request) {
        if (Objects.isNull(request) || StringUtils.isBlank(request.getUserName())) {
            throw new ApiException(ErrorCode.PARAM_VALIDATE_ERROR);
        }
        String userName = request.getUserName().trim();
        HttpServletRequest httpRequest = ClientRequestInfo.currentRequest();
        String clientIp = ClientRequestInfo.getClientIp(httpRequest);
        String userLimitKey = LIMIT_USER_KEY_PREFIX + userName.toLowerCase(Locale.ROOT);
        String ipLimitKey = StringUtils.isBlank(clientIp) ? null : LIMIT_IP_KEY_PREFIX + clientIp;
        boolean userExceeded = incrementLimit(userLimitKey);
        boolean ipExceeded = Objects.nonNull(ipLimitKey) && incrementLimit(ipLimitKey);
        if (userExceeded || ipExceeded) {
            throw new ApiException(ErrorCode.FORGOT_PASSWORD_TOO_FREQUENT);
        }

        UserBO user = userRepository.getUserByUserName(userName);
        boolean matched = false;
        if (Objects.nonNull(user) && StringUtils.isNotBlank(user.getUserId())
            && Objects.isNull(requestRepository.findPendingByUserId(user.getUserId()))) {
            PasswordResetRequestBO requestBO = new PasswordResetRequestBO();
            requestBO.setRequestId(UUID.randomUUID().toString().replace("-", ""));
            requestBO.setUserId(user.getUserId());
            requestBO.setUserName(user.getUserName());
            requestBO.setStatus(STATUS_PENDING);
            requestBO.setRequestIp(clientIp);
            long now = System.currentTimeMillis();
            requestBO.setCreateTime(now);
            requestBO.setUpdateTime(now);
            requestRepository.createRequest(requestBO);
            matched = true;
        }
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("requested", true);
        detail.put("matched", matched);
        detail.put("requestIp", clientIp);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTH)
            .setAction("auth.password.forgot")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType(TARGET_USER)
            .setTargetName(userName)
            .setDetail(auditService.serializeDetail(detail)));
        return new ForgotPasswordResult(true, SUBMITTED_MESSAGE);
    }

    /**
     * 查询找回申请列表，status 为空时返回全部
     */
    public List<PasswordResetRequestView> listRequests(Integer status) {
        List<PasswordResetRequestBO> requests = requestRepository.queryRequests(status);
        if (Objects.isNull(requests) || requests.isEmpty()) {
            return Collections.emptyList();
        }
        List<PasswordResetRequestView> views = new ArrayList<>(requests.size());
        for (PasswordResetRequestBO request : requests) {
            views.add(toView(request));
        }
        return views;
    }

    /**
     * 办结找回申请：重置目标用户密码并返回一次性临时密码
     */
    public ResetPasswordResult complete(String requestId, String remark) {
        PasswordResetRequestBO request = getPendingRequest(requestId);
        UserBO user = userRepository.getUserByUserId(request.getUserId());
        if (Objects.isNull(user)) {
            throw new ApiException(ErrorCode.USER_NOT_FIND);
        }
        String handleBy = currentUserId();
        String handleByName = currentOperatorName();
        ResetPasswordResult result = userService.resetPassword(request.getUserId());
        requestRepository.updateRequestStatus(request.getRequestId(), STATUS_COMPLETED,
            handleBy, handleByName, remark, System.currentTimeMillis());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("requestId", request.getRequestId());
        detail.put("remark", remark);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.ADMIN)
            .setAction("user.password_reset_request.complete")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.HIGH)
            .setTargetType(TARGET_USER)
            .setTargetId(request.getUserId())
            .setTargetName(request.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
        return result;
    }

    /**
     * 取消找回申请，不做密码重置
     */
    public Boolean cancel(String requestId, String remark) {
        PasswordResetRequestBO request = getPendingRequest(requestId);
        String handleBy = currentUserId();
        String handleByName = currentOperatorName();
        requestRepository.updateRequestStatus(request.getRequestId(), STATUS_CANCELLED,
            handleBy, handleByName, remark, System.currentTimeMillis());
        Map<String, Object> detail = new LinkedHashMap<>();
        detail.put("requestId", request.getRequestId());
        detail.put("remark", remark);
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.ADMIN)
            .setAction("user.password_reset_request.cancel")
            .setOutcome(AuditOutcome.SUCCESS)
            .setRiskLevel(AuditRiskLevel.MEDIUM)
            .setTargetType(TARGET_USER)
            .setTargetId(request.getUserId())
            .setTargetName(request.getUserName())
            .setDetail(auditService.serializeDetail(detail)));
        return true;
    }

    /**
     * 基于缓存原子递增实现限流计数，避免并发或多实例下 exists + set 穿透
     */
    private boolean incrementLimit(String key) {
        long count = cacheClient.increment(key, 1L);
        if (count == 1L) {
            cacheClient.expire(key, LIMIT_SECONDS);
        }
        return count > 1L;
    }

    private PasswordResetRequestBO getPendingRequest(String requestId) {
        if (StringUtils.isBlank(requestId)) {
            throw new ApiException(ErrorCode.PASSWORD_RESET_REQUEST_NOT_FIND);
        }
        PasswordResetRequestBO request = requestRepository.getByRequestId(requestId.trim());
        if (Objects.isNull(request)) {
            throw new ApiException(ErrorCode.PASSWORD_RESET_REQUEST_NOT_FIND);
        }
        if (!Objects.equals(STATUS_PENDING, request.getStatus())) {
            throw new ApiException(ErrorCode.PASSWORD_RESET_REQUEST_HANDLED);
        }
        return request;
    }

    private String currentUserId() {
        String userId = authService.getCurrentUserId();
        if (StringUtils.isBlank(userId)) {
            throw new ApiException(ErrorCode.USER_TOKEN_INVALID);
        }
        return userId;
    }

    /**
     * 当前操作人展示名：优先昵称，昵称为空回退用户名
     */
    private String currentOperatorName() {
        UserDetail detail = authService.getUserDetail();
        if (Objects.isNull(detail)) {
            return null;
        }
        return StringUtils.defaultIfBlank(detail.getNickName(), detail.getUserName());
    }

    private static PasswordResetRequestView toView(PasswordResetRequestBO request) {
        PasswordResetRequestView view = new PasswordResetRequestView();
        view.setRequestId(request.getRequestId());
        view.setUserId(request.getUserId());
        view.setUserName(request.getUserName());
        view.setStatus(request.getStatus());
        view.setRequestIp(request.getRequestIp());
        view.setHandleBy(request.getHandleBy());
        view.setHandleByName(request.getHandleByName());
        view.setRemark(request.getRemark());
        view.setCreateTime(request.getCreateTime());
        view.setUpdateTime(request.getUpdateTime());
        return view;
    }
}
