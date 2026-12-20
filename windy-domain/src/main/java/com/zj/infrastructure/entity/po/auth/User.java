package com.zj.infrastructure.entity.po.auth;

import lombok.Data;

@Data
public class User {

    private Long id;

    /**
     * 用户ID
     */
    private String userId;

    /**
     * 用户名称
     */
    private String userName;

    /**
     * 用户昵称
     */
    private String nickName;

    /**
     * 用户密码
     */
    private String password;

    /**
     * 密码加密盐
     */
    private String salt;

    /**
     * 登录后是否需要重置密码 1 是 0 否
     */
    private Integer passwordResetRequired;

    /**
     * 组织ID
     */
    private String groupId;

    /**
     * 用户状态 1 正常 0 冻结
     */
    private Integer status;

    /**
     * 创建时间
     */
    private Long createTime;

    /**
     * 修改时间
     */
    private Long updateTime;

    /**
     * 密码最后修改时间
     */
    private Long passwordUpdateTime;

    /**
     * 最后登录时间
     */
    private Long lastLoginTime;

    /**
     * 最后登录IP
     */
    private String lastLoginIp;

    /**
     * 账号锁定截止时间
     */
    private Long lockUntil;

    /**
     * 临时密码过期时间
     */
    private Long passwordExpireTime;

    /**
     * 是否启用MFA 1 是 0 否
     */
    private Integer mfaEnabled;

    /**
     * MFA TOTP 密钥
     */
    private String mfaSecret;

    /**
     * MFA 最近使用的时间步
     */
    private Long mfaLastUsedStep;
}
