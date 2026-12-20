package com.zj.auth.audit;

import javax.servlet.http.HttpServletRequest;
import org.apache.commons.lang.StringUtils;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 审计上下文中的客户端请求信息提取。
 *
 * @author guyuelan
 */
public final class ClientRequestInfo {

    private static final int MAX_IP_LENGTH = 64;

    private static final int MAX_USER_AGENT_LENGTH = 512;

    private static final int MAX_URI_LENGTH = 512;

    private ClientRequestInfo() {
    }

    /**
     * 获取当前线程绑定的 HTTP 请求，异步线程或定时任务返回 null
     */
    public static HttpServletRequest currentRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes) {
            return ((ServletRequestAttributes) attributes).getRequest();
        }
        return null;
    }

    /**
     * 解析客户端真实IP：优先取代理链路的第一个地址，最后回退到连接地址
     */
    public static String getClientIp(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (StringUtils.isNotBlank(forwardedFor)) {
            String[] parts = forwardedFor.split(",");
            for (String part : parts) {
                String candidate = part.trim();
                if (StringUtils.isNotBlank(candidate) && !"unknown".equalsIgnoreCase(candidate)) {
                    return truncate(candidate, MAX_IP_LENGTH);
                }
            }
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.isNotBlank(realIp) && !"unknown".equalsIgnoreCase(realIp.trim())) {
            return truncate(realIp.trim(), MAX_IP_LENGTH);
        }
        return truncate(request.getRemoteAddr(), MAX_IP_LENGTH);
    }

    public static String getUserAgent(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return truncate(request.getHeader("User-Agent"), MAX_USER_AGENT_LENGTH);
    }

    public static String getRequestUri(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return truncate(request.getRequestURI(), MAX_URI_LENGTH);
    }

    public static String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
