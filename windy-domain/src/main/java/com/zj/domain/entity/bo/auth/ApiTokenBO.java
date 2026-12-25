package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 用户签发的 API 访问凭证。
 *
 * @author guyuelan
 */
@Data
public class ApiTokenBO {

    /**
     * token 标识，对外可见，用于吊销
     */
    private String tokenId;

    /**
     * 归属用户ID
     */
    private String userId;

    /**
     * token 名称
     */
    private String tokenName;

    /**
     * token 明文的 SHA-256 摘要，库内不保存明文
     */
    private String tokenHash;

    /**
     * 授权范围类型：1 跟随用户全部权限，2 指定资源
     */
    private Integer scopeType;

    /**
     * 指定资源ID列表，逗号分隔
     */
    private String scopeResources;

    /**
     * 允许的HTTP方法列表，逗号分隔，为空表示不限制
     */
    private String scopeOperate;

    /**
     * 过期时间戳，毫秒
     */
    private Long expireTime;

    /**
     * 状态：1 正常，0 已吊销
     */
    private Integer status;

    /**
     * 创建时间戳，毫秒
     */
    private Long createTime;

    /**
     * 最近一次使用时间戳，毫秒
     */
    private Long lastUsedTime;
}
