package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 外部身份提供商账号与平台用户的绑定关系。
 *
 * @author guyuelan
 */
@Data
public class UserIdentityBO {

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
     * 外部身份唯一标识，OIDC 为 sub，CAS/LDAP 为用户标识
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
