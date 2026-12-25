package com.zj.infrastructure.entity.po.auth;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

@Data
@TableName("user_password_history")
public class UserPasswordHistory {

    private Long id;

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
