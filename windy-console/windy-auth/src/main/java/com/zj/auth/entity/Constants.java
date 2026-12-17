package com.zj.auth.entity;

public class Constants {
    public static final String TOKEN_VERSION_KEY = "version";
    public static final String TOKEN_VERSION = "v1";
    public static final String TOKEN_ISS = "Windy";
    public static final String TOKEN_ISS_KEY = "iss";
    public static final String TOKEN_SUB_KEY = "sub";
    public static final String TOKEN_IAT_KEY = "iat";
    public static final String TOKEN_EXP_KEY = "exp";
    public static final String TOKEN_JTI_KEY = "jti";
    public static final String TOKEN_TYPE_KEY = "typ";
    public static final String TOKEN_TYPE_WEB = "WEB";
    public static final String TOKEN_PREFIX = "Bearer ";
    public static final String API_TOKEN_PREFIX = "wdy_";
    public static final String AUTHORIZATION_KEY = "Authorization";
    public static final String JSON_MEDIA_TYPE = "application/json;charset=UTF-8";
    public static final String ANY_OPERATE = "*";
    public static final String USER_LOGIN_URL = "/v1/devops/user/login";
    public static final String USER_LOGOUT_URL = "/v1/devops/user/logout";
    public static final String USER_DETAIL_URL = "/v1/devops/user/detail";
    public static final String USER_PASSWORD_URL_PATTERN = "/v1/devops/users/*/password";
    public static final String SSO_API_PREFIX = "/v1/devops/sso";
    public static final String API_TOKEN_API_PREFIX = "/v1/devops/user/api-tokens";
    public static final String USER_MENU_URL = "/v1/devops/auth/menus";
    public static final String USER_QUERY_URL = "/v1/devops/user";
    public static final String USER_RESOURCES_URL = "/v1/devops/user/resources";
    public static final String GROUP_USER_TREE_URL = "/v1/devops/group/user/tree";
}
