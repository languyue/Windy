package com.zj.demand.entity;

import lombok.Data;

/**
 * 空间成员：请求只用 userId，响应回填展示所需的最小字段，不透出密码摘要等敏感信息。
 *
 * @author guyuelan
 */
@Data
public class SpaceMemberDto {

    /**
     * 空间ID
     */
    private String spaceId;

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
     * 是否空间管理员（空间创建者）
     */
    private Boolean admin;
}
