package com.zj.service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.support.json.ContractJson;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * Nacos 注册中心客户端：走 HTTP OpenAPI，不引入 Nacos SDK。
 */
@Slf4j
@Component
public class NacosRegistryClient implements EnvironmentRegistryClient {

  private static final String TYPE = "NACOS";

  private static final String DEFAULT_GROUP = "DEFAULT_GROUP";

  private static final String VIEW_NAMESPACE_PREFIX = "windy-";

  private static final long TOKEN_TTL_MILLIS = 30 * 60 * 1000L;

  private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");

  private final OkHttpClient httpClient = new OkHttpClient.Builder()
      .sslSocketFactory(SSLSocketClient.getSSLSocketFactory(), SSLSocketClient.getX509TrustManager())
      .hostnameVerifier(SSLSocketClient.getHostnameVerifier())
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .writeTimeout(10, TimeUnit.SECONDS)
      .build();

  private final Map<String, TokenCache> tokenCache = new ConcurrentHashMap<>();

  private static class TokenCache {

    private String token;

    private long expireAt;
  }

  @Override
  public String type() {
    return TYPE;
  }

  @Override
  public boolean ping(RegistryConfig config) {
    if (Objects.isNull(config)) {
      return false;
    }
    String first = EnvironmentNetworkSupport.firstAddress(config.getServerAddr());
    if (StringUtils.isBlank(first)) {
      return false;
    }
    return EnvironmentNetworkSupport.tcpReachable(first, 8848);
  }

  @Override
  public boolean ensureViewNamespace(RegistryConfig config, String envCode) {
    if (Objects.isNull(config) || StringUtils.isBlank(envCode)) {
      return false;
    }
    String base = baseUrl(config);
    if (StringUtils.isBlank(base)) {
      return false;
    }
    String namespaceId = VIEW_NAMESPACE_PREFIX + envCode;
    FormBody.Builder form = new FormBody.Builder()
        .add("customNamespaceId", namespaceId)
        .add("namespaceName", namespaceId)
        .add("namespaceDesc", "Windy project env view");
    String token = token(config);
    if (StringUtils.isNotBlank(token)) {
      form.add("accessToken", token);
    }
    Request request = new Request.Builder()
        .url(base + "/nacos/v1/ns/namespace")
        .post(form.build())
        .build();
    try (Response response = httpClient.newCall(request).execute()) {
      String body = response.body() == null ? "" : response.body().string();
      String lower = body.toLowerCase(Locale.ROOT);
      if (lower.contains("true") || lower.contains("already") || lower.contains("exist")
          || lower.contains("duplicate") || body.contains("已存在")) {
        return true;
      }
      log.warn("nacos create namespace failed namespace={} code={} body={}", namespaceId,
          response.code(), body);
      return false;
    } catch (Exception e) {
      log.warn("nacos create namespace error namespace={} message={}", namespaceId, e.getMessage());
      return false;
    }
  }

  @Override
  public void deleteViewNamespace(RegistryConfig config, String envCode) {
    if (Objects.isNull(config) || StringUtils.isBlank(envCode)) {
      return;
    }
    String base = baseUrl(config);
    if (StringUtils.isBlank(base)) {
      return;
    }
    String namespaceId = VIEW_NAMESPACE_PREFIX + envCode;
    HttpUrl url = HttpUrl.parse(base + "/nacos/v1/ns/namespace");
    if (Objects.isNull(url)) {
      return;
    }
    HttpUrl.Builder builder = url.newBuilder().addQueryParameter("namespaceId", namespaceId);
    addToken(builder, config);
    Request request = new Request.Builder().url(builder.build()).delete().build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (!response.isSuccessful()) {
        log.info("nacos delete namespace failed namespace={} code={}", namespaceId, response.code());
      }
    } catch (Exception e) {
      log.warn("nacos delete namespace error namespace={} message={}", namespaceId, e.getMessage());
    }
  }

  @Override
  public List<String> listServices(RegistryConfig config, String envCode) {
    List<String> services = new ArrayList<>();
    if (Objects.isNull(config)) {
      return services;
    }
    String base = baseUrl(config);
    HttpUrl url = StringUtils.isBlank(base) ? null : HttpUrl.parse(base + "/nacos/v1/ns/service/list");
    if (Objects.isNull(url)) {
      return services;
    }
    HttpUrl.Builder builder = url.newBuilder()
        .addQueryParameter("pageNo", "1")
        .addQueryParameter("pageSize", "1000")
        .addQueryParameter("groupName", group(config));
    String namespace = namespaceId(config, envCode);
    if (StringUtils.isNotBlank(namespace)) {
      builder.addQueryParameter("namespaceId", namespace);
    }
    addToken(builder, config);
    Request request = new Request.Builder().url(builder.build()).get().build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (!response.isSuccessful()) {
        return services;
      }
      String body = response.body() == null ? "" : response.body().string();
      JsonNode root = ContractJson.readTree(body);
      if (Objects.isNull(root)) {
        return services;
      }
      JsonNode doms = root.get("doms");
      if (Objects.nonNull(doms) && doms.isArray()) {
        for (JsonNode dom : doms) {
          if (dom.isTextual() && StringUtils.isNotBlank(dom.asText())) {
            services.add(dom.asText());
          }
        }
      }
    } catch (Exception e) {
      log.warn("nacos list services error addr={} message={}", config.getServerAddr(), e.getMessage());
    }
    return services;
  }

  @Override
  public List<RegistryInstance> listInstances(RegistryConfig config, String envCode,
      String serviceName) {
    List<RegistryInstance> instances = new ArrayList<>();
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName)) {
      return instances;
    }
    String base = baseUrl(config);
    HttpUrl url = StringUtils.isBlank(base) ? null : HttpUrl.parse(base + "/nacos/v1/ns/instance/list");
    if (Objects.isNull(url)) {
      return instances;
    }
    HttpUrl.Builder builder = url.newBuilder()
        .addQueryParameter("serviceName", serviceName)
        .addQueryParameter("groupName", group(config))
        .addQueryParameter("healthyOnly", "false");
    String namespace = namespaceId(config, envCode);
    if (StringUtils.isNotBlank(namespace)) {
      builder.addQueryParameter("namespaceId", namespace);
    }
    addToken(builder, config);
    Request request = new Request.Builder().url(builder.build()).get().build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (!response.isSuccessful()) {
        return instances;
      }
      String body = response.body() == null ? "" : response.body().string();
      JsonNode root = ContractJson.readTree(body);
      if (Objects.isNull(root)) {
        return instances;
      }
      JsonNode hosts = root.get("hosts");
      if (Objects.nonNull(hosts) && hosts.isArray()) {
        for (JsonNode host : hosts) {
          RegistryInstance instance = new RegistryInstance();
          instance.setInstanceId(text(host, "instanceId"));
          instance.setIp(text(host, "ip"));
          instance.setPort(intValue(host, "port"));
          instance.setWeight(doubleValue(host, "weight"));
          instance.setHealthy(boolValue(host, "healthy"));
          instance.setEnabled(boolValue(host, "enabled"));
          instance.setEphemeral(boolValue(host, "ephemeral"));
          Map<String, String> metadata = new LinkedHashMap<>();
          JsonNode metaNode = host.get("metadata");
          if (Objects.nonNull(metaNode) && metaNode.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> fields = metaNode.fields();
            while (fields.hasNext()) {
              Map.Entry<String, JsonNode> entry = fields.next();
              metadata.put(entry.getKey(), entry.getValue().isTextual()
                  ? entry.getValue().asText() : entry.getValue().toString());
            }
          }
          instance.setMetadata(metadata);
          instance.setMirror("true".equalsIgnoreCase(metadata.get("windy-mirror")));
          instances.add(instance);
        }
      }
    } catch (Exception e) {
      log.warn("nacos list instances error service={} message={}", serviceName, e.getMessage());
    }
    return instances;
  }

  @Override
  public boolean registerInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance) {
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName) || Objects.isNull(instance)
        || StringUtils.isBlank(instance.getIp()) || Objects.isNull(instance.getPort())) {
      return false;
    }
    String base = baseUrl(config);
    HttpUrl url = StringUtils.isBlank(base) ? null : HttpUrl.parse(base + "/nacos/v1/ns/instance");
    if (Objects.isNull(url)) {
      return false;
    }
    String metadata = ContractJson.write(Objects.isNull(instance.getMetadata())
        ? Collections.emptyMap() : instance.getMetadata());
    FormBody.Builder form = new FormBody.Builder()
        .add("serviceName", serviceName)
        .add("groupName", group(config))
        .add("ip", instance.getIp())
        .add("port", String.valueOf(instance.getPort()))
        .add("enabled", String.valueOf(!Boolean.FALSE.equals(instance.getEnabled())))
        .add("healthy", String.valueOf(!Boolean.FALSE.equals(instance.getHealthy())))
        .add("ephemeral", String.valueOf(Boolean.TRUE.equals(instance.getEphemeral())))
        .add("weight", String.valueOf(Objects.isNull(instance.getWeight()) ? 1.0 : instance.getWeight()))
        .add("metadata", StringUtils.isBlank(metadata) ? "{}" : metadata);
    String namespace = namespaceId(config, envCode);
    if (StringUtils.isNotBlank(namespace)) {
      form.add("namespaceId", namespace);
    }
    String token = token(config);
    if (StringUtils.isNotBlank(token)) {
      form.add("accessToken", token);
    }
    Request request = new Request.Builder().url(url).post(form.build()).build();
    try (Response response = httpClient.newCall(request).execute()) {
      String body = response.body() == null ? "" : response.body().string();
      String trim = body.trim();
      return response.isSuccessful()
          && ("ok".equalsIgnoreCase(trim) || "true".equalsIgnoreCase(trim));
    } catch (Exception e) {
      log.warn("nacos register instance error service={} message={}", serviceName, e.getMessage());
      return false;
    }
  }

  @Override
  public boolean deregisterInstance(RegistryConfig config, String envCode, String serviceName,
      RegistryInstance instance) {
    if (Objects.isNull(config) || StringUtils.isBlank(serviceName) || Objects.isNull(instance)
        || StringUtils.isBlank(instance.getIp()) || Objects.isNull(instance.getPort())) {
      return false;
    }
    String base = baseUrl(config);
    HttpUrl url = StringUtils.isBlank(base) ? null : HttpUrl.parse(base + "/nacos/v1/ns/instance");
    if (Objects.isNull(url)) {
      return false;
    }
    HttpUrl.Builder builder = url.newBuilder()
        .addQueryParameter("serviceName", serviceName)
        .addQueryParameter("groupName", group(config))
        .addQueryParameter("ip", instance.getIp())
        .addQueryParameter("port", String.valueOf(instance.getPort()))
        .addQueryParameter("ephemeral",
            String.valueOf(Boolean.TRUE.equals(instance.getEphemeral())));
    String namespace = namespaceId(config, envCode);
    if (StringUtils.isNotBlank(namespace)) {
      builder.addQueryParameter("namespaceId", namespace);
    }
    addToken(builder, config);
    Request request = new Request.Builder().url(builder.build()).delete().build();
    try (Response response = httpClient.newCall(request).execute()) {
      String body = response.body() == null ? "" : response.body().string();
      String trim = body.trim();
      return response.isSuccessful()
          && ("ok".equalsIgnoreCase(trim) || "true".equalsIgnoreCase(trim));
    } catch (Exception e) {
      log.warn("nacos deregister instance error service={} message={}", serviceName, e.getMessage());
      return false;
    }
  }

  private String baseUrl(RegistryConfig config) {
    if (Objects.isNull(config)) {
      return "";
    }
    String first = EnvironmentNetworkSupport.firstAddress(config.getServerAddr());
    if (StringUtils.isBlank(first)) {
      return "";
    }
    String base = first;
    if (!base.startsWith("http://") && !base.startsWith("https://")) {
      base = "http://" + base;
    }
    while (base.endsWith("/")) {
      base = base.substring(0, base.length() - 1);
    }
    return base;
  }

  private String namespaceId(RegistryConfig config, String envCode) {
    if (StringUtils.isNotBlank(envCode)) {
      return VIEW_NAMESPACE_PREFIX + envCode;
    }
    return Objects.isNull(config) ? "" : StringUtils.trimToEmpty(config.getNamespace());
  }

  private String group(RegistryConfig config) {
    if (Objects.isNull(config) || StringUtils.isBlank(config.getGroup())) {
      return DEFAULT_GROUP;
    }
    return config.getGroup().trim();
  }

  private void addToken(HttpUrl.Builder builder, RegistryConfig config) {
    String token = token(config);
    if (StringUtils.isNotBlank(token)) {
      builder.addQueryParameter("accessToken", token);
    }
  }

  private String token(RegistryConfig config) {
    if (Objects.isNull(config) || StringUtils.isBlank(config.getUsername())) {
      return "";
    }
    String base = baseUrl(config);
    if (StringUtils.isBlank(base)) {
      return "";
    }
    String key = base + "|" + config.getUsername() + "|"
        + StringUtils.defaultString(config.getPassword());
    long now = System.currentTimeMillis();
    TokenCache cache = tokenCache.get(key);
    if (Objects.nonNull(cache) && cache.expireAt > now) {
      return cache.token;
    }
    FormBody form = new FormBody.Builder()
        .add("username", config.getUsername())
        .add("password", StringUtils.defaultString(config.getPassword()))
        .build();
    Request request = new Request.Builder().url(base + "/nacos/v1/auth/login").post(form).build();
    try (Response response = httpClient.newCall(request).execute()) {
      String body = response.body() == null ? "" : response.body().string();
      if (!response.isSuccessful()) {
        log.warn("nacos login failed addr={} code={}", base, response.code());
        return "";
      }
      JsonNode node = ContractJson.readTree(body);
      String accessToken = Objects.isNull(node) || !node.has("accessToken")
          ? "" : node.get("accessToken").asText();
      if (StringUtils.isNotBlank(accessToken)) {
        TokenCache newCache = new TokenCache();
        newCache.token = accessToken;
        newCache.expireAt = now + TOKEN_TTL_MILLIS;
        tokenCache.put(key, newCache);
      }
      return accessToken;
    } catch (Exception e) {
      log.warn("nacos login error addr={} message={}", base, e.getMessage());
      return "";
    }
  }

  private String text(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return Objects.isNull(value) || value.isNull() ? null : value.asText();
  }

  private Integer intValue(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return Objects.isNull(value) || value.isNull() ? null : value.asInt();
  }

  private Double doubleValue(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return Objects.isNull(value) || value.isNull() ? null : value.asDouble();
  }

  private Boolean boolValue(JsonNode node, String field) {
    JsonNode value = node.get(field);
    return Objects.isNull(value) || value.isNull() ? null : value.asBoolean();
  }
}
