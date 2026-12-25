package com.zj.service.service;

import com.zj.contract.model.pipeline.EnvAccessParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.enums.RegistryType;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.apache.commons.lang.StringUtils;

/**
 * 环境连接参数与注册中心列表的解析、脱敏与密钥合并。
 */
public final class EnvironmentParamSupport {

  public static final String SECRET_MASK = "******";

  public static final String DEFAULT_SSH_PATH = "/opt/app";

  private EnvironmentParamSupport() {
  }

  public static String stringValue(Map<String, Object> map, String key) {
    if (Objects.isNull(map)) {
      return null;
    }
    Object value = map.get(key);
    if (Objects.isNull(value)) {
      return null;
    }
    return String.valueOf(value).trim();
  }

  public static boolean isKeepSecret(String value) {
    return StringUtils.isBlank(value) || SECRET_MASK.equals(value.trim());
  }

  public static K8SAccessParams toK8SParams(Map<String, Object> map, K8SAccessParams existing) {
    K8SAccessParams params = new K8SAccessParams();
    String apiService = stringValue(map, "apiService");
    params.setApiService(apiService != null ? apiService
        : existing != null ? existing.getApiService() : null);
    String token = stringValue(map, "token");
    if (isKeepSecret(token)) {
      params.setToken(existing != null ? existing.getToken() : null);
    } else {
      params.setToken(token);
    }
    String repository = stringValue(map, "repository");
    params.setRepository(repository != null ? repository
        : existing != null ? existing.getRepository() : null);
    String secretName = stringValue(map, "secretName");
    params.setSecretName(secretName != null ? secretName
        : existing != null ? existing.getSecretName() : null);
    String namespace = stringValue(map, "namespace");
    if (StringUtils.isNotBlank(namespace)) {
      params.setNamespace(namespace);
    } else if (existing != null) {
      params.setNamespace(existing.getNamespace());
    }
    return params;
  }

  public static SSHParams toSSHParams(Map<String, Object> map, SSHParams existing) {
    SSHParams params = new SSHParams();
    String sshIp = stringValue(map, "sshIp");
    params.setSshIp(sshIp != null ? sshIp : existing != null ? existing.getSshIp() : null);
    Integer sshPort = null;
    String sshPortText = stringValue(map, "sshPort");
    if (StringUtils.isNotBlank(sshPortText)) {
      try {
        sshPort = Integer.valueOf(sshPortText);
      } catch (NumberFormatException e) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
    } else if (existing != null && existing.getSshPort() != null) {
      sshPort = existing.getSshPort();
    } else {
      sshPort = 22;
    }
    params.setSshPort(sshPort);
    String user = stringValue(map, "user");
    params.setUser(user != null ? user : existing != null ? existing.getUser() : null);
    String password = stringValue(map, "password");
    if (isKeepSecret(password)) {
      params.setPassword(existing != null ? existing.getPassword() : null);
    } else {
      params.setPassword(password);
    }
    String portRange = stringValue(map, "portRange");
    if (portRange != null) {
      params.setPortRange(StringUtils.isBlank(portRange) ? null : portRange);
    } else if (existing != null) {
      params.setPortRange(existing.getPortRange());
    }
    String remotePath = stringValue(map, "remotePath");
    if (StringUtils.isNotBlank(remotePath)) {
      params.setRemotePath(remotePath);
    } else if (existing != null && StringUtils.isNotBlank(existing.getRemotePath())) {
      params.setRemotePath(existing.getRemotePath());
    } else {
      params.setRemotePath(DEFAULT_SSH_PATH);
    }
    return params;
  }

  public static Map<String, Object> toPlainMap(EnvAccessParams accessParams) {
    Map<String, Object> map = new LinkedHashMap<>();
    if (accessParams instanceof K8SAccessParams) {
      K8SAccessParams params = (K8SAccessParams) accessParams;
      map.put("apiService", nvl(params.getApiService()));
      map.put("token", nvl(params.getToken()));
      map.put("repository", nvl(params.getRepository()));
      map.put("secretName", nvl(params.getSecretName()));
      map.put("namespace", nvl(params.getNamespace()));
    } else if (accessParams instanceof SSHParams) {
      SSHParams params = (SSHParams) accessParams;
      map.put("sshIp", nvl(params.getSshIp()));
      map.put("sshPort", params.getSshPort() == null ? 22 : params.getSshPort());
      map.put("user", nvl(params.getUser()));
      map.put("password", nvl(params.getPassword()));
      map.put("portRange", nvl(params.getPortRange()));
      map.put("remotePath", nvl(params.getRemotePath()));
    }
    return map;
  }

  public static Map<String, Object> toMaskedMap(EnvAccessParams accessParams) {
    Map<String, Object> map = toPlainMap(accessParams);
    maskValue(map, "token");
    maskValue(map, "password");
    return map;
  }

  private static void maskValue(Map<String, Object> map, String key) {
    if (!map.containsKey(key)) {
      return;
    }
    Object value = map.get(key);
    if (value != null && StringUtils.isNotBlank(String.valueOf(value))) {
      map.put(key, SECRET_MASK);
    } else {
      map.put(key, "");
    }
  }

  public static List<RegistryConfig> copyRegistries(List<RegistryConfig> source) {
    List<RegistryConfig> result = new ArrayList<>();
    if (Objects.isNull(source)) {
      return result;
    }
    for (RegistryConfig item : source) {
      if (Objects.isNull(item)) {
        continue;
      }
      RegistryConfig copy = new RegistryConfig();
      copy.setType(item.getType());
      copy.setName(item.getName());
      copy.setServerAddr(item.getServerAddr());
      copy.setNamespace(item.getNamespace());
      copy.setGroup(item.getGroup());
      copy.setUsername(item.getUsername());
      copy.setPassword(item.getPassword());
      result.add(copy);
    }
    return result;
  }

  public static List<RegistryConfig> maskRegistries(List<RegistryConfig> source) {
    List<RegistryConfig> result = copyRegistries(source);
    for (RegistryConfig item : result) {
      if (StringUtils.isNotBlank(item.getPassword())) {
        item.setPassword(SECRET_MASK);
      } else {
        item.setPassword("");
      }
    }
    return result;
  }

  /**
   * 校验并合并注册中心列表：密码留空或为掩码时沿用原配置中的密码
   */
  public static List<RegistryConfig> normalizeRegistries(List<RegistryConfig> incoming,
      List<RegistryConfig> existing) {
    List<RegistryConfig> result = new ArrayList<>();
    if (Objects.isNull(incoming)) {
      return result;
    }
    for (int index = 0; index < incoming.size(); index++) {
      RegistryConfig raw = incoming.get(index);
      if (Objects.isNull(raw)) {
        continue;
      }
      String type = raw.getType() == null ? "" : raw.getType().trim().toUpperCase(Locale.ROOT);
      if (!RegistryType.NACOS.getType().equals(type)
          && !RegistryType.ZOOKEEPER.getType().equals(type)) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
      String serverAddr = raw.getServerAddr() == null ? "" : raw.getServerAddr().trim();
      if (serverAddr.isEmpty()) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
      RegistryConfig config = new RegistryConfig();
      config.setType(type);
      config.setName(trimToEmpty(raw.getName()));
      config.setServerAddr(serverAddr);
      config.setNamespace(trimToEmpty(raw.getNamespace()));
      config.setGroup(trimToEmpty(raw.getGroup()));
      config.setUsername(trimToEmpty(raw.getUsername()));
      String password = raw.getPassword();
      if (isKeepSecret(password)) {
        RegistryConfig old = matchOldRegistry(existing, index, config);
        password = old != null && old.getPassword() != null ? old.getPassword() : "";
      }
      config.setPassword(password == null ? "" : password);
      result.add(config);
    }
    return result;
  }

  private static RegistryConfig matchOldRegistry(List<RegistryConfig> existing, int index,
      RegistryConfig target) {
    if (Objects.isNull(existing) || existing.isEmpty()) {
      return null;
    }
    if (index < existing.size()) {
      RegistryConfig candidate = existing.get(index);
      if (Objects.nonNull(candidate) && Objects.equals(candidate.getType(), target.getType())
          && Objects.equals(candidate.getServerAddr(), target.getServerAddr())) {
        return candidate;
      }
    }
    for (RegistryConfig candidate : existing) {
      if (Objects.isNull(candidate) || !Objects.equals(candidate.getType(), target.getType())) {
        continue;
      }
      if (Objects.equals(candidate.getServerAddr(), target.getServerAddr())
          && Objects.equals(candidate.getNamespace(), target.getNamespace())
          && Objects.equals(candidate.getGroup(), target.getGroup())
          && Objects.equals(candidate.getName(), target.getName())) {
        return candidate;
      }
    }
    for (RegistryConfig candidate : existing) {
      if (Objects.nonNull(candidate) && Objects.equals(candidate.getType(), target.getType())
          && Objects.equals(candidate.getServerAddr(), target.getServerAddr())) {
        return candidate;
      }
    }
    return null;
  }

  public static String normalizeBasePath(String remotePath) {
    if (StringUtils.isBlank(remotePath)) {
      return DEFAULT_SSH_PATH;
    }
    String path = remotePath.trim();
    while (path.length() > 1 && path.endsWith("/")) {
      path = path.substring(0, path.length() - 1);
    }
    return path;
  }

  public static String projectRemotePath(String baselineRemotePath, String envCode) {
    return normalizeBasePath(baselineRemotePath) + "/windy/" + envCode;
  }

  private static String nvl(String value) {
    return value == null ? "" : value;
  }

  private static String trimToEmpty(String value) {
    return value == null ? "" : value.trim();
  }
}
