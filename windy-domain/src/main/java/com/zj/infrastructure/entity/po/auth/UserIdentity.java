package com.zj.infrastructure.entity.po.auth;

import lombok.Data;

@Data
public class UserIdentity {

    private Long id;

    /**
     * 平台用户ID
     */
    private String userId;

    /**
     * 认证方式类型：OIDC/CAS/LDAP
     */
    private String providerType;

    /**
     * 提供商标识
     */
    private String providerId;

    /**
     * 外部身份唯一标识
     */
    private String externalId;

    /**
     * 外部身份的展示名称
     */
    private String displayName;

    /**
     * 创建时间戳，毫秒
     */
    private Long createTime;

    /**
     * 更新时间戳，毫秒
     */
    private Long updateTime;
}
