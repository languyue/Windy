package com.zj.auth.service;

import com.zj.auth.config.SecurityProperties;
import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * 泄露密码检测。
 *
 * <p>默认使用内置的常见泄露口令字典离线比对；开启 {@code windy.security.password.breach-check-online}
 * 后额外通过 Have I Been Pwned 的 k-anonymity 接口在线查询，只上传 SHA-1 摘要前 5 位，
 * 网络异常时 fail-open 放行，避免外部服务不可用导致无法修改密码。</p>
 *
 * @author guyuelan
 */
@Slf4j
@Component
public class BreachedPasswordChecker {

    private static final String DICTIONARY_RESOURCE = "/security/leaked-passwords.txt";

    private static final String ONLINE_API_PREFIX = "https://api.pwnedpasswords.com/range/";

    private static final int CONNECT_TIMEOUT_MS = 2000;

    private static final int READ_TIMEOUT_MS = 3000;

    private final SecurityProperties securityProperties;

    private final Set<String> leakedPasswords;

    public BreachedPasswordChecker(SecurityProperties securityProperties) {
        this.securityProperties = securityProperties == null ? new SecurityProperties()
            : securityProperties;
        this.leakedPasswords = loadDictionary();
    }

    /**
     * 判断密码是否命中泄露口令字典或在线泄露库
     */
    public boolean isBreached(String rawPassword) {
        if (StringUtils.isBlank(rawPassword)) {
            return false;
        }
        String normalized = rawPassword.trim().toLowerCase(Locale.ROOT);
        if (leakedPasswords.contains(normalized)) {
            return true;
        }
        if (securityProperties.getPassword().isBreachCheckOnline()) {
            return checkOnline(rawPassword);
        }
        return false;
    }

    private Set<String> loadDictionary() {
        InputStream stream = BreachedPasswordChecker.class.getResourceAsStream(DICTIONARY_RESOURCE);
        if (stream == null) {
            log.warn("leaked password dictionary is missing, resource={}", DICTIONARY_RESOURCE);
            return Collections.emptySet();
        }
        Set<String> passwords = new HashSet<>();
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String value = line.trim();
                if (value.isEmpty() || value.startsWith("#")) {
                    continue;
                }
                passwords.add(value.toLowerCase(Locale.ROOT));
            }
        } catch (Exception e) {
            log.warn("load leaked password dictionary failed", e);
        }
        return Collections.unmodifiableSet(passwords);
    }

    private boolean checkOnline(String rawPassword) {
        try {
            String sha1 = sha1Hex(rawPassword);
            String prefix = sha1.substring(0, 5);
            String suffix = sha1.substring(5);
            HttpURLConnection connection = (HttpURLConnection) new URL(
                ONLINE_API_PREFIX + prefix).openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setRequestProperty("User-Agent", "Windy-Password-Check");
            connection.setRequestProperty("Add-Padding", "true");
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                log.warn("online breached password check failed, status={}",
                    connection.getResponseCode());
                return false;
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                connection.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    int separator = line.indexOf(':');
                    if (separator <= 0) {
                        continue;
                    }
                    String candidate = line.substring(0, separator).trim();
                    if (suffix.equalsIgnoreCase(candidate)) {
                        return true;
                    }
                }
            }
            return false;
        } catch (Exception e) {
            log.warn("online breached password check failed, fail-open: {}", e.getMessage());
            return false;
        }
    }

    private String sha1Hex(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-1");
        byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
        StringBuilder builder = new StringBuilder(bytes.length * 2);
        for (byte item : bytes) {
            builder.append(Character.forDigit((item >> 4) & 0xF, 16));
            builder.append(Character.forDigit(item & 0xF, 16));
        }
        return builder.toString().toUpperCase(Locale.ROOT);
    }
}
