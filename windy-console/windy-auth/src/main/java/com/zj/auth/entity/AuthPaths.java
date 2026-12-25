package com.zj.auth.entity;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * 认证与鉴权路径白名单的唯一声明处。
 *
 * <p>过滤器、安全配置、权限服务与控制器拦截都引用这里，避免多处维护后出现口径漂移。</p>
 *
 * @author guyuelan
 */
public final class AuthPaths {

    /**
     * 无需登录即可访问的路径
     */
    public static final List<String> WHITE_LIST;

    /**
     * 登录后即可访问的个人接口，不参与资源鉴权
     */
    public static final List<String> PERSONAL_APIS;

    /**
     * 凭证与会话管理及高风险人工审批接口，只能由 Web 会话访问；API Token 不得管理会话、修改密码、
     * 管理 token 或执行发布审批，避免受限 token 自我增殖为全权 token 或绕过人工卡点。
     */
    public static final List<String> WEB_SESSION_ONLY_APIS;

    /**
     * 需要强制重置密码时仍然放行的接口
     */
    public static final List<String> PASSWORD_RESET_ALLOWED;

    static {
        List<String> whiteList = new ArrayList<>();
        whiteList.add(Constants.USER_LOGIN_URL);
        whiteList.add(Constants.USER_FORGOT_PASSWORD_URL);
        whiteList.add(Constants.USER_TOKEN_REFRESH_URL);
        whiteList.add(Constants.USER_LOGOUT_URL);
        whiteList.add("/");
        whiteList.add("/logo.svg");
        whiteList.add("/login");
        whiteList.add("/v1/devops/system/version");
        whiteList.add("/v1/devops/pipeline/web/hook");
        whiteList.add(Constants.PIPELINE_FINISHED_URL);
        whiteList.add(Constants.ENVIRONMENT_DEPLOY_CALLBACK_URL);
        // master 执行 PR 审核/合并节点时的内部回调入口
        whiteList.add(Constants.PIPELINE_PR_INTERNAL_API_PREFIX + "/**");
        whiteList.add(Constants.SSO_API_PREFIX + "/**");
        whiteList.add("/css/**");
        whiteList.add("/js/**");
        whiteList.add("/img/**");
        whiteList.add("/images/**");
        whiteList.add("/webjars/**");
        whiteList.add("/fonts/**");
        whiteList.add("/media/**");
        whiteList.add("/static/**");
        WHITE_LIST = Collections.unmodifiableList(whiteList);

        List<String> personalApis = new ArrayList<>();
        personalApis.add(Constants.USER_DETAIL_URL);
        personalApis.add(Constants.USER_LOGOUT_URL);
        personalApis.add(Constants.USER_PASSWORD_URL_PATTERN);
        personalApis.add(Constants.USER_MENU_URL);
        personalApis.add(Constants.USER_QUERY_URL);
        personalApis.add(Constants.USER_RESOURCES_URL);
        personalApis.add(Constants.GROUP_USER_TREE_URL);
        personalApis.add(Constants.API_TOKEN_API_PREFIX + "/**");
        personalApis.add(Constants.USER_SESSIONS_URL);
        personalApis.add(Constants.USER_SESSIONS_URL + "/**");
        personalApis.add(Constants.ENVIRONMENT_API_PREFIX);
        personalApis.add(Constants.ENVIRONMENT_API_PREFIX + "/**");
        PERSONAL_APIS = Collections.unmodifiableList(personalApis);

        List<String> webSessionOnly = new ArrayList<>();
        webSessionOnly.add(Constants.USER_PASSWORD_URL_PATTERN);
        webSessionOnly.add(Constants.API_TOKEN_API_PREFIX + "/**");
        webSessionOnly.add(Constants.USER_SESSIONS_URL);
        webSessionOnly.add(Constants.USER_SESSIONS_URL + "/**");
        webSessionOnly.add(Constants.PASSWORD_RESET_REQUEST_API_PREFIX);
        webSessionOnly.add(Constants.PASSWORD_RESET_REQUEST_API_PREFIX + "/**");
        webSessionOnly.add(Constants.ADMIN_USER_SESSIONS_URL);
        webSessionOnly.add(Constants.ADMIN_USER_SESSIONS_PATTERN);
        // 发布审批属于高风险人工决策，只允许 Web 会话操作
        webSessionOnly.add(Constants.PIPELINE_APPROVAL_URL);
        // 管理员 API Token 治理只允许 Web 会话操作
        webSessionOnly.add(Constants.ADMIN_API_TOKEN_API_PREFIX);
        webSessionOnly.add(Constants.ADMIN_API_TOKEN_API_PREFIX + "/**");
        WEB_SESSION_ONLY_APIS = Collections.unmodifiableList(webSessionOnly);

        PASSWORD_RESET_ALLOWED = Collections.unmodifiableList(Arrays.asList(
            Constants.USER_DETAIL_URL,
            Constants.USER_LOGOUT_URL,
            Constants.USER_PASSWORD_URL_PATTERN));
    }

    private AuthPaths() {
    }
}
