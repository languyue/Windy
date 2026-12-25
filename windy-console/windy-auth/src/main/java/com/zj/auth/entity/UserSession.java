package com.zj.auth.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

@Data
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class UserSession implements UserDetails {

    private UserBO userBO;

    private String token;

    private Long expireTime;

    /**
     * 凭证类型
     */
    private TokenType tokenType;

    /**
     * API Token 指定的资源ID列表，为空表示跟随用户全部权限
     */
    private List<String> scopeResources;

    /**
     * API Token 允许的HTTP方法列表，为空表示不限制操作
     */
    private List<String> scopeOperates;

    /**
     * API Token 标识，仅 API Token 调用时存在，用于审计追溯具体凭证
     */
    private String tokenId;

    /**
     * API Token 名称，仅 API Token 调用时存在
     */
    private String tokenName;

    /**
     * 会话登录方式，用于区分本地密码登录与 SSO 登录
     */
    private LoginType loginType;

    /**
     * 会话唯一标识，同时作为 JWT 的 jti，用于多端会话管理
     */
    private String sessionId;

    /**
     * 登录IP
     */
    private String loginIp;

    /**
     * 登录客户端标识
     */
    private String userAgent;

    /**
     * 会话创建时间
     */
    private Long createTime;

    /**
     * 最近一次访问时间
     */
    private Long lastAccessTime;

    /**
     * 刷新凭证，访问凭证过期后用于换取新凭证
     */
    private String refreshToken;

    /**
     * 刷新凭证过期时间戳（毫秒），与会话绝对过期时间一致
     */
    private Long refreshExpireTime;

    public UserSession(UserBO userBO) {
        this.userBO = userBO;
    }

    @JsonIgnore
    public String getUserId() {
        return Objects.isNull(userBO) ? null : userBO.getUserId();
    }

    /**
     * 登录后是否必须先重置密码
     */
    @JsonIgnore
    public boolean isPasswordResetRequired() {
        return Objects.nonNull(userBO) && Objects.equals(1, userBO.getPasswordResetRequired());
    }

    @JsonIgnore
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return Collections.emptyList();
    }

    @JsonIgnore
    @Override
    public String getPassword() {
        return Objects.isNull(userBO) ? null : userBO.getPassword();
    }

    @JsonIgnore
    @Override
    public String getUsername() {
        return Objects.isNull(userBO) ? null : userBO.getUserName();
    }

    @JsonIgnore
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @JsonIgnore
    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @JsonIgnore
    @Override
    public boolean isCredentialsNonExpired() {
        if (Objects.isNull(expireTime)) {
            return true;
        }
        return System.currentTimeMillis() < expireTime;
    }

    @JsonIgnore
    @Override
    public boolean isEnabled() {
        return Objects.nonNull(userBO)
            && Objects.equals(userBO.getStatus(), UserStatus.NORMAL.getType());
    }
}
