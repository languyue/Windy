package com.zj.common.utils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * OAuth2 client_credentials 令牌获取工具：纯 JDK 实现并缓存 access_token。
 *
 * <p>common 层不引入 OkHttp/Jackson，这里用 HttpURLConnection 发请求、正则读取令牌字段，
 * 供 console 的连接测试与 master 的运行期鉴权共用。</p>
 *
 * @author guyuelan
 */
public final class OAuth2TokenFetcher {

  private static final int CONNECT_TIMEOUT_MS = 5000;
  private static final int READ_TIMEOUT_MS = 10000;
  private static final int DEFAULT_EXPIRE_SECONDS = 300;
  private static final Pattern ACCESS_TOKEN_PATTERN = Pattern
      .compile("\"access_token\"\\s*:\\s*\"([^\"]+)\"");
  private static final Pattern EXPIRES_IN_PATTERN = Pattern
      .compile("\"expires_in\"\\s*:\\s*\"?([0-9]+)\"?");
  private static final Map<String, CachedToken> TOKEN_CACHE = new ConcurrentHashMap<>();

  private OAuth2TokenFetcher() {
  }

  /**
   * 获取 access_token，命中缓存时直接返回。
   *
   * @throws IllegalStateException 令牌地址为空或换取失败
   */
  public static String fetchToken(String tokenUrl, String clientId, String clientSecret,
      String scope) {
    if (isBlank(tokenUrl)) {
      throw new IllegalStateException("OAuth2 tokenUrl 不能为空");
    }
    if (isBlank(clientId) || isBlank(clientSecret)) {
      throw new IllegalStateException("OAuth2 clientId/clientSecret 不能为空");
    }
    String cacheKey = tokenUrl + "|" + clientId + "|" + (scope == null ? "" : scope);
    long now = System.currentTimeMillis();
    CachedToken cached = TOKEN_CACHE.get(cacheKey);
    if (Objects.nonNull(cached) && cached.expireAt > now) {
      return cached.token;
    }
    TokenResponse response = requestToken(tokenUrl, clientId, clientSecret, scope);
    long ttlSeconds = response.expiresIn > 60
        ? response.expiresIn - 30 : Math.max(10, response.expiresIn / 2);
    TOKEN_CACHE.put(cacheKey, new CachedToken(response.token, now + ttlSeconds * 1000L));
    return response.token;
  }

  private static TokenResponse requestToken(String tokenUrl, String clientId, String clientSecret,
      String scope) {
    HttpURLConnection connection = null;
    try {
      URL url = new URL(tokenUrl);
      connection = (HttpURLConnection) url.openConnection();
      connection.setRequestMethod("POST");
      connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
      connection.setReadTimeout(READ_TIMEOUT_MS);
      connection.setDoOutput(true);
      connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
      StringBuilder form = new StringBuilder("grant_type=client_credentials");
      form.append("&client_id=").append(encode(clientId));
      form.append("&client_secret=").append(encode(clientSecret));
      if (!isBlank(scope)) {
        form.append("&scope=").append(encode(scope));
      }
      try (OutputStream output = connection.getOutputStream()) {
        output.write(form.toString().getBytes(StandardCharsets.UTF_8));
      }
      int status = connection.getResponseCode();
      String body = readBody(
          status >= 400 ? connection.getErrorStream() : connection.getInputStream());
      if (status < 200 || status >= 300) {
        throw new IllegalStateException(
            "OAuth2 获取令牌失败 status=" + status + " response=" + truncate(body));
      }
      Matcher tokenMatcher = ACCESS_TOKEN_PATTERN.matcher(body);
      if (!tokenMatcher.find()) {
        throw new IllegalStateException("OAuth2 响应缺少 access_token：" + truncate(body));
      }
      int expiresIn = DEFAULT_EXPIRE_SECONDS;
      Matcher expiresMatcher = EXPIRES_IN_PATTERN.matcher(body);
      if (expiresMatcher.find()) {
        try {
          expiresIn = Integer.parseInt(expiresMatcher.group(1));
        } catch (NumberFormatException ignored) {
          // 非法过期时间按默认值处理
        }
      }
      return new TokenResponse(tokenMatcher.group(1), expiresIn);
    } catch (IOException e) {
      throw new IllegalStateException("OAuth2 获取令牌失败：" + e.getMessage(), e);
    } finally {
      if (Objects.nonNull(connection)) {
        connection.disconnect();
      }
    }
  }

  private static String readBody(InputStream input) throws IOException {
    if (Objects.isNull(input)) {
      return "";
    }
    try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      byte[] buffer = new byte[1024];
      int length;
      while ((length = stream.read(buffer)) != -1) {
        output.write(buffer, 0, length);
      }
      return new String(output.toByteArray(), StandardCharsets.UTF_8);
    }
  }

  private static String encode(String value) {
    try {
      return URLEncoder.encode(value, "UTF-8");
    } catch (Exception e) {
      return value;
    }
  }

  private static String truncate(String text) {
    if (Objects.isNull(text) || text.length() <= 300) {
      return text;
    }
    return text.substring(0, 300) + "...";
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }

  private static final class CachedToken {

    private final String token;

    private final long expireAt;

    private CachedToken(String token, long expireAt) {
      this.token = token;
      this.expireAt = expireAt;
    }
  }

  private static final class TokenResponse {

    private final String token;

    private final int expiresIn;

    private TokenResponse(String token, int expiresIn) {
      this.token = token;
      this.expiresIn = expiresIn;
    }
  }
}
