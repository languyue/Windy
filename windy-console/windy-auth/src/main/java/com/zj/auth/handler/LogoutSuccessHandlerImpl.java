package com.zj.auth.handler;


import com.zj.auth.entity.Constants;
import com.zj.auth.entity.UserSession;
import com.zj.auth.token.TokenService;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.json.WireJson;
import com.zj.contract.model.rpc.ResponseMeta;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import javax.servlet.ServletException;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.stereotype.Component;

/**
 * 登出时只吊销 Web 会话，API Token 需在 token 管理中单独吊销。
 *
 * @author guyuelan
 */
@Component
public class LogoutSuccessHandlerImpl implements LogoutSuccessHandler {

    private final TokenService tokenService;

    public LogoutSuccessHandlerImpl(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    @Override
    public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response, Authentication authentication) throws IOException, ServletException {
        UserSession session = tokenService.resolveWebSession(request);
        if (Objects.nonNull(session)) {
            tokenService.revokeWebSession(session.getUserId());
        }
        response.setStatus(HttpStatus.OK.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(Constants.JSON_MEDIA_TYPE);
        PrintWriter writer = response.getWriter();
        ResponseMeta responseMeta = new ResponseMeta(ErrorCode.SUCCESS);
        writer.print(WireJson.write(responseMeta));
        writer.flush();
    }
}
