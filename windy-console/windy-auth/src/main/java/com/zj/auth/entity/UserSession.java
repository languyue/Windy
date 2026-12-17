package com.zj.auth.entity;

import com.zj.contract.interaction.auth.LoginType;
import com.zj.contract.interaction.auth.TokenType;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.enums.UserStatus;
import lombok.Data;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Data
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
     * 会话登录方式，用于区分本地密码登录与 SSO 登录
     */
    private LoginType loginType;

    public UserSession(UserBO userBO) {
        this.userBO = userBO;
    }

    public String getUserId(){
        return userBO.getUserId();
    }

    /**
     * 登录后是否必须先重置密码
     */
    public boolean isPasswordResetRequired() {
        return Objects.equals(1, userBO.getPasswordResetRequired());
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return Collections.emptyList();
    }

    @Override
    public String getPassword() {
        return userBO.getPassword();
    }

    @Override
    public String getUsername() {
        return userBO.getUserName();
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        if (Objects.isNull(expireTime)) {
            return true;
        }
        return System.currentTimeMillis() < expireTime;
    }

    @Override
    public boolean isEnabled() {
        return Objects.equals(userBO.getStatus(), UserStatus.NORMAL.getType());
    }
}
