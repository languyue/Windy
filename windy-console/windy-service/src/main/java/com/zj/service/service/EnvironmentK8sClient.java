package com.zj.service.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.support.json.ContractJson;
import com.zj.service.entity.EnvironmentCheckResult;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

/**
 * K8S 集群直连客户端：负责连通性检测、命名空间管理以及 ExternalName 兜底服务维护。
 */
@Slf4j
@Component
public class EnvironmentK8sClient {

  private static final MediaType JSON_MEDIA_TYPE = MediaType.get("application/json; charset=utf-8");

  private final OkHttpClient httpClient = new OkHttpClient.Builder()
      .sslSocketFactory(SSLSocketClient.getSSLSocketFactory(), SSLSocketClient.getX509TrustManager())
      .hostnameVerifier(SSLSocketClient.getHostnameVerifier())
      .connectTimeout(5, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .writeTimeout(10, TimeUnit.SECONDS)
      .build();

  public EnvironmentCheckResult checkCluster(K8SAccessParams params) {
    String base = apiBase(params);
    if (StringUtils.isBlank(base)) {
      return EnvironmentCheckResult.of(false, "K8S 集群地址不能为空");
    }
    Request request = requestBuilder(base + "/api/v1/namespaces?limit=1", params).get().build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (response.isSuccessful()) {
        return EnvironmentCheckResult.of(true, "K8S 集群连接正常");
      }
      return EnvironmentCheckResult.of(false, "K8S 集群连接失败：" + errorMessage(response));
    } catch (Exception e) {
      log.warn("k8s check cluster failed addr={} message={}", params.getApiService(), e.getMessage());
      return EnvironmentCheckResult.of(false, "K8S 集群连接失败：" + e.getMessage());
    }
  }

  public EnvironmentCheckResult checkNamespace(K8SAccessParams params, String namespace) {
    String base = apiBase(params);
    if (StringUtils.isBlank(base)) {
      return EnvironmentCheckResult.of(false, "K8S 集群地址不能为空");
    }
    if (StringUtils.isBlank(namespace)) {
      return EnvironmentCheckResult.of(false, "K8S 命名空间不能为空");
    }
    Request request = requestBuilder(base + "/api/v1/namespaces/" + namespace, params)
        .get().build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (response.code() == 200) {
        return EnvironmentCheckResult.of(true, "K8S 命名空间正常：" + namespace);
      }
      if (response.code() == 404) {
        return EnvironmentCheckResult.of(false, "K8S 命名空间不存在：" + namespace);
      }
      return EnvironmentCheckResult.of(false, "K8S 命名空间检测失败：" + errorMessage(response));
    } catch (Exception e) {
      log.warn("k8s check namespace failed namespace={} message={}", namespace, e.getMessage());
      return EnvironmentCheckResult.of(false, "K8S 集群连接失败：" + e.getMessage());
    }
  }

  /**
   * 创建命名空间，成功返回 null，失败返回错误信息
   */
  public String createNamespace(K8SAccessParams params, String namespace) {
    String base = apiBase(params);
    if (StringUtils.isBlank(base)) {
      return "K8S 集群地址不能为空";
    }
    if (StringUtils.isBlank(namespace)) {
      return "K8S 命名空间不能为空";
    }
    Map<String, Object> labels = new LinkedHashMap<>();
    labels.put("windy-managed", "true");
    Map<String, Object> metadata = new LinkedHashMap<>();
    metadata.put("name", namespace);
    metadata.put("labels", labels);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("apiVersion", "v1");
    body.put("kind", "Namespace");
    body.put("metadata", metadata);
    Request request = requestBuilder(base + "/api/v1/namespaces", params)
        .post(RequestBody.create(JSON_MEDIA_TYPE, ContractJson.write(body)))
        .build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (response.isSuccessful() || response.code() == 409) {
        return null;
      }
      return errorMessage(response);
    } catch (Exception e) {
      log.warn("k8s create namespace failed namespace={} message={}", namespace, e.getMessage());
      return e.getMessage();
    }
  }

  public void deleteNamespace(K8SAccessParams params, String namespace) {
    String base = apiBase(params);
    if (StringUtils.isBlank(base) || StringUtils.isBlank(namespace)) {
      return;
    }
    Request request = requestBuilder(base + "/api/v1/namespaces/" + namespace, params)
        .delete().build();
    try (Response response = httpClient.newCall(request).execute()) {
      log.info("k8s delete namespace namespace={} code={}", namespace, response.code());
    } catch (Exception e) {
      log.warn("k8s delete namespace failed namespace={} message={}", namespace, e.getMessage());
    }
  }

  /**
   * 创建指向基线服务的 ExternalName Service（先删后建保证幂等），成功返回 null
   */
  public String applyExternalNameService(K8SAccessParams params, String namespace,
      String serviceName, String externalName) {
    if (Objects.isNull(params)) {
      return "K8S 连接参数为空";
    }
    String base = apiBase(params);
    if (StringUtils.isBlank(base)) {
      return "K8S 集群地址不能为空";
    }
    if (StringUtils.isBlank(namespace) || StringUtils.isBlank(serviceName)
        || StringUtils.isBlank(externalName)) {
      return "ExternalName 服务参数不完整";
    }
    deleteService(params, namespace, serviceName);
    Map<String, Object> labels = new LinkedHashMap<>();
    labels.put("windy-fallback", "true");
    labels.put("windy-env", namespace);
    Map<String, Object> metadata = new LinkedHashMap<>();
    metadata.put("name", serviceName);
    metadata.put("labels", labels);
    Map<String, Object> spec = new LinkedHashMap<>();
    spec.put("type", "ExternalName");
    spec.put("externalName", externalName);
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("apiVersion", "v1");
    body.put("kind", "Service");
    body.put("metadata", metadata);
    body.put("spec", spec);
    Request request = requestBuilder(
        base + "/api/v1/namespaces/" + namespace + "/services", params)
        .post(RequestBody.create(JSON_MEDIA_TYPE, ContractJson.write(body)))
        .build();
    try (Response response = httpClient.newCall(request).execute()) {
      if (response.isSuccessful() || response.code() == 409) {
        return null;
      }
      return errorMessage(response);
    } catch (Exception e) {
      log.warn("k8s apply external name service failed namespace={} service={} message={}",
          namespace, serviceName, e.getMessage());
      return e.getMessage();
    }
  }

  public void deleteService(K8SAccessParams params, String namespace, String serviceName) {
    String base = apiBase(params);
    if (StringUtils.isBlank(base) || StringUtils.isBlank(namespace)
        || StringUtils.isBlank(serviceName)) {
      return;
    }
    Request request = requestBuilder(
        base + "/api/v1/namespaces/" + namespace + "/services/" + serviceName, params)
        .delete().build();
    try (Response response = httpClient.newCall(request).execute()) {
      log.info("k8s delete service namespace={} service={} code={}", namespace, serviceName,
          response.code());
    } catch (Exception e) {
      log.warn("k8s delete service failed namespace={} service={} message={}", namespace,
          serviceName, e.getMessage());
    }
  }

  private String apiBase(K8SAccessParams params) {
    if (Objects.isNull(params) || StringUtils.isBlank(params.getApiService())) {
      return "";
    }
    String base = params.getApiService().trim();
    if (!base.startsWith("http://") && !base.startsWith("https://")) {
      base = "https://" + base;
    }
    while (base.endsWith("/")) {
      base = base.substring(0, base.length() - 1);
    }
    return base;
  }

  private Request.Builder requestBuilder(String url, K8SAccessParams params) {
    Request.Builder builder = new Request.Builder().url(url).header("Accept", "application/json");
    if (Objects.nonNull(params) && StringUtils.isNotBlank(params.getToken())) {
      builder.header("Authorization", "Bearer " + params.getToken().trim());
    }
    return builder;
  }

  private String errorMessage(Response response) {
    String body = null;
    try {
      body = response.body() == null ? null : response.body().string();
    } catch (Exception ignore) {
      // 忽略读取失败
    }
    String detail = null;
    if (StringUtils.isNotBlank(body)) {
      try {
        JsonNode node = ContractJson.readTree(body);
        if (Objects.nonNull(node) && node.has("message")) {
          detail = node.get("message").asText();
        }
      } catch (Exception ignore) {
        // 非 JSON 响应按 HTTP 状态码返回
      }
    }
    if (StringUtils.isBlank(detail)) {
      detail = "HTTP " + response.code();
    }
    return EnvironmentTimeSupport.truncate(detail, 200);
  }
}
