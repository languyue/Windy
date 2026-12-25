package com.zj.common.permission;

import lombok.Getter;

/**
 * 控制台接口权限点，按“业务模块:动作”划分。
 *
 * <p>权限点由控制器上的 {@link RequiresPermission} 声明为唯一真源，
 * 启动时自动同步到资源表作为角色授权视图。</p>
 *
 * @author guyuelan
 */
@Getter
public enum PermissionPoint {

    AUTH_READ("auth:read", "用户角色-查看", 10),
    AUTH_WRITE("auth:write", "用户角色-管理", 11),
    AUDIT_READ("audit:read", "系统审计-查看", 12),

    DEMAND_READ("demand:read", "需求工作项-查看", 20),
    DEMAND_WRITE("demand:write", "需求工作项-管理", 21),

    FEATURE_READ("feature:read", "测试用例-查看", 30),
    FEATURE_WRITE("feature:write", "测试用例-管理", 31),
    FEATURE_EXECUTE("feature:execute", "测试用例-执行", 32),

    PIPELINE_READ("pipeline:read", "流水线-查看", 40),
    PIPELINE_WRITE("pipeline:write", "流水线-管理", 41),
    PIPELINE_EXECUTE("pipeline:execute", "流水线-执行", 42),
    PIPELINE_APPROVE("pipeline:approve", "流水线-审批", 43),

    SERVICE_READ("service:read", "服务管理-查看", 50),
    SERVICE_WRITE("service:write", "服务管理-管理", 51),

    ENV_READ("env:read", "环境管理-查看", 52),
    ENV_WRITE("env:write", "环境管理-管理", 53),

    METRICS_READ("metrics:read", "度量统计-查看", 60),

    SYSTEM_READ("system:read", "系统配置-查看", 70),
    SYSTEM_WRITE("system:write", "系统配置-管理", 71);

    private final String code;

    private final String name;

    private final int sortOrder;

    PermissionPoint(String code, String name, int sortOrder) {
        this.code = code;
        this.name = name;
        this.sortOrder = sortOrder;
    }
}
