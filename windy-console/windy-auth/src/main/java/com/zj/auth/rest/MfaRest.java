package com.zj.auth.rest;

import com.zj.auth.service.MfaService;
import com.zj.contract.interaction.auth.MfaDisableRequest;
import com.zj.contract.interaction.auth.MfaEnableRequest;
import com.zj.contract.interaction.auth.MfaSetupResult;
import com.zj.contract.interaction.auth.MfaStatusView;
import com.zj.contract.model.rpc.ResponseMeta;
import com.zj.contract.support.exception.ErrorCode;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 当前用户的两步验证（TOTP）管理。
 *
 * <p>仅允许 Web 会话访问（见 {@code AuthPaths.WEB_SESSION_ONLY_APIS}），
 * API Token 不得管理两步验证。</p>
 *
 * @author guyuelan
 */
@RestController
@RequestMapping("/v1/devops/user/mfa")
public class MfaRest {

    private final MfaService mfaService;

    public MfaRest(MfaService mfaService) {
        this.mfaService = mfaService;
    }

    @GetMapping("/status")
    public ResponseMeta<MfaStatusView> status() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, mfaService.getStatus());
    }

    @PostMapping("/setup")
    public ResponseMeta<MfaSetupResult> setup() {
        return new ResponseMeta<>(ErrorCode.SUCCESS, mfaService.setup());
    }

    @PostMapping("/enable")
    public ResponseMeta<Boolean> enable(@RequestBody MfaEnableRequest request) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, mfaService.enable(request));
    }

    @PostMapping("/disable")
    public ResponseMeta<Boolean> disable(@RequestBody MfaDisableRequest request) {
        return new ResponseMeta<>(ErrorCode.SUCCESS, mfaService.disable(request));
    }
}
