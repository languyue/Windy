package com.zj.domain.entity.bo.auth;

import lombok.Data;

/**
 * 用户历史密码摘要。
 *
 * @author guyuelan
 */
@Data
public class UserPasswordHistoryBO {

    /**
     * 用户ID
     */
    private String userId;

    /**
     * 历史密码摘要
     */
    private String passwordHash;

    /**
     * 创建时间戳（毫秒）
     */
    private Long createTime;
}
