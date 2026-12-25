package com.zj.auth.permission;

import com.zj.common.permission.PermissionPoint;
import lombok.Getter;

/**
 * 控制台接口映射规则：HTTP 方法 + 路径模式 -> 权限点。
 *
 * @author guyuelan
 */
@Getter
public class PermissionRule {

    public static final String ANY_METHOD = "*";

    private final String httpMethod;

    private final String pathPattern;

    private final PermissionPoint permissionPoint;

    public PermissionRule(String httpMethod, String pathPattern,
        PermissionPoint permissionPoint) {
        this.httpMethod = httpMethod;
        this.pathPattern = pathPattern;
        this.permissionPoint = permissionPoint;
    }
}
