package com.zj.auth.handler;

import com.zj.common.audit.AuditCategory;
import com.zj.common.audit.AuditEvent;
import com.zj.common.audit.AuditOutcome;
import com.zj.common.audit.AuditRiskLevel;
import com.zj.auth.audit.AuditService;
import com.zj.auth.entity.Constants;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.WireJson;
import com.zj.contract.model.rpc.ResponseMeta;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * 无权限访问处理器：记录访问拒绝审计后返回 403。
 *
 * @author guyuelan
 */
@Component
public class UserAccessDeniedHandler implements AccessDeniedHandler {

    private final AuditService auditService;

    public UserAccessDeniedHandler(AuditService auditService) {
        this.auditService = auditService;
    }

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException accessDeniedException) throws IOException, ServletException {
        auditService.record(new AuditEvent()
            .setCategory(AuditCategory.AUTHORIZATION)
            .setAction("authz.access_denied")
            .setOutcome(AuditOutcome.DENIED)
            .setRiskLevel(AuditRiskLevel.HIGH)
            .setErrorCode(ErrorCode.USER_NOT_HAVE_PERMISSION.getCode())
            .setErrorMessage(ErrorCode.USER_NOT_HAVE_PERMISSION.getMessage()));
        response.setStatus(HttpStatus.FORBIDDEN.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(Constants.JSON_MEDIA_TYPE);
        PrintWriter writer = response.getWriter();
        ResponseMeta responseMeta = new ResponseMeta(ErrorCode.USER_NOT_HAVE_PERMISSION);
        writer.print(WireJson.write(responseMeta));
        writer.flush();
    }
}
