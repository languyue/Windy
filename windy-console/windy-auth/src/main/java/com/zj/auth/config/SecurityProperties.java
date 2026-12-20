package com.zj.auth.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 登录安全与密码策略配置。
 *
 * @author guyuelan
 */
@Data
@ConfigurationProperties(prefix = "windy.security")
public class SecurityProperties {

    private Login login = new Login();

    private Password password = new Password();

    public Login getLogin() {
        return login == null ? new Login() : login;
    }

    public void setLogin(Login login) {
        this.login = login;
    }

    public Password getPassword() {
        return password == null ? new Password() : password;
    }

    public void setPassword(Password password) {
        this.password = password;
    }

    /**
     * 登录失败锁定配置
     */
    @Data
    public static class Login {

        /**
         * 窗口期内允许的最大失败次数，达到后锁定账号
         */
        private int maxFailures = 5;

        /**
         * 失败计数统计窗口（秒），默认 15 分钟
         */
        private int failureWindowSeconds = 900;

        /**
         * 账号锁定时长（分钟），默认 15 分钟
         */
        private int lockMinutes = 15;

        /**
         * 是否开启「仅 SSO 登录」，开启后禁止本地账号密码登录
         */
        private boolean ssoOnly = false;
    }

    /**
     * 密码复杂度与历史配置
     */
    @Data
    public static class Password {

        /**
         * 密码最小长度
         */
        private int minLength = 8;

        /**
         * 密码最大长度（BCrypt 只处理前 72 字节，过长的密码应提前拒绝）
         */
        private int maxLength = 64;

        /**
         * 至少包含的字符类别数（大写字母、小写字母、数字、特殊字符）
         */
        private int requireCharClasses = 3;

        /**
         * 禁止复用的最近密码数量
         */
        private int historySize = 5;

        /**
         * 密码有效期（天），小于等于 0 表示不强制过期
         */
        private int expireDays = 0;

        /**
         * 管理员重置密码生成的临时密码有效期（小时），小于等于 0 表示不限期
         */
        private int temporaryExpireHours = 24;

        /**
         * 是否通过在线泄露密码库（Have I Been Pwned k-anonymity）检测新密码
         */
        private boolean breachCheckOnline = false;
    }
}
