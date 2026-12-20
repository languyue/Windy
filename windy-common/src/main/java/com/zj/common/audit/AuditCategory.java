package com.zj.common.audit;

/**
 * 审计事件类别。
 *
 * @author guyuelan
 */
public enum AuditCategory {

    /**
     * 登录、登出、SSO、密码等认证事件
     */
    AUTH,

    /**
     * 用户、角色、资源等管理操作
     */
    ADMIN,

    /**
     * 访问拒绝等鉴权事件
     */
    AUTHORIZATION,

    /**
     * 系统配置、定时清理等系统事件
     */
    SYSTEM,

    /**
     * 需求、缺陷、迭代、空间、工作项、工作任务等研发协作操作
     */
    WORKITEM,

    /**
     * 功能、用例、执行点、任务、模板等测试管理操作
     */
    FEATURE,

    /**
     * 流水线、发布、回滚、节点等交付操作
     */
    PIPELINE,

    /**
     * 微服务、环境、接口资源等服务管理操作
     */
    SERVICE
}
