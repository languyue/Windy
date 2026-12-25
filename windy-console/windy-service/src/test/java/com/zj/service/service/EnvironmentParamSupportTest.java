package com.zj.service.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.model.pipeline.EnvAccessParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.support.exception.ApiException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 环境连接参数解析、脱敏与注册中心密钥合并回归。
 *
 * @author guyuelan
 */
public class EnvironmentParamSupportTest {

  @Test
  void stringValueShouldHandleNullMissingNullAndTrim() {
    assertNull(EnvironmentParamSupport.stringValue(null, "key"));
    Map<String, Object> map = new HashMap<>();
    map.put("nullValue", null);
    map.put("number", 42);
    map.put("padded", "  text  ");
    map.put("blank", "   ");

    assertNull(EnvironmentParamSupport.stringValue(map, "missing"));
    assertNull(EnvironmentParamSupport.stringValue(map, "nullValue"));
    assertEquals("42", EnvironmentParamSupport.stringValue(map, "number"));
    assertEquals("text", EnvironmentParamSupport.stringValue(map, "padded"));
    assertEquals("", EnvironmentParamSupport.stringValue(map, "blank"));
  }

  @Test
  void isKeepSecretShouldTreatBlankAndMaskAsKeep() {
    assertTrue(EnvironmentParamSupport.isKeepSecret(null));
    assertTrue(EnvironmentParamSupport.isKeepSecret(""));
    assertTrue(EnvironmentParamSupport.isKeepSecret("   "));
    assertTrue(EnvironmentParamSupport.isKeepSecret("******"));
    assertTrue(EnvironmentParamSupport.isKeepSecret(" ****** "));
    assertFalse(EnvironmentParamSupport.isKeepSecret("secret"));
    assertFalse(EnvironmentParamSupport.isKeepSecret("***"));
  }

  @Test
  void toK8SParamsShouldPreferIncomingValues() {
    K8SAccessParams existing = k8s("oldApi", "oldToken", "oldRepo", "oldSecret", "oldNs");
    Map<String, Object> map = new HashMap<>();
    map.put("apiService", "https://k8s");
    map.put("token", "newToken");
    map.put("repository", "registry.example.com");
    map.put("secretName", "newSecret");
    map.put("namespace", "prod");

    K8SAccessParams result = EnvironmentParamSupport.toK8SParams(map, existing);

    assertEquals("https://k8s", result.getApiService());
    assertEquals("newToken", result.getToken());
    assertEquals("registry.example.com", result.getRepository());
    assertEquals("newSecret", result.getSecretName());
    assertEquals("prod", result.getNamespace());
  }

  @Test
  void toK8SParamsShouldKeepExistingSecretAndFallbackWhenBlank() {
    K8SAccessParams existing = k8s("oldApi", "oldToken", "oldRepo", "oldSecret", "oldNs");
    Map<String, Object> map = new HashMap<>();
    map.put("token", "******");
    map.put("namespace", "   ");

    K8SAccessParams result = EnvironmentParamSupport.toK8SParams(map, existing);

    assertEquals("oldApi", result.getApiService());
    assertEquals("oldToken", result.getToken());
    assertEquals("oldRepo", result.getRepository());
    assertEquals("oldSecret", result.getSecretName());
    assertEquals("oldNs", result.getNamespace());
  }

  @Test
  void toK8SParamsShouldTreatBlankTokenAsKeepAndSupportNullExisting() {
    K8SAccessParams existing = k8s("oldApi", "oldToken", "oldRepo", "oldSecret", "oldNs");
    Map<String, Object> map = new HashMap<>();
    map.put("token", "  ");
    K8SAccessParams result = EnvironmentParamSupport.toK8SParams(map, existing);
    assertEquals("oldToken", result.getToken());

    K8SAccessParams empty = EnvironmentParamSupport.toK8SParams(null, null);
    assertNull(empty.getApiService());
    assertNull(empty.getToken());
    assertNull(empty.getRepository());
    assertNull(empty.getSecretName());
    assertNull(empty.getNamespace());
  }

  @Test
  void toSSHParamsShouldPreferIncomingValues() {
    SSHParams existing = ssh("oldIp", 22, "oldUser", "oldPwd", "10000-20000", "/old");
    Map<String, Object> map = new HashMap<>();
    map.put("sshIp", "10.0.0.9");
    map.put("sshPort", "2222");
    map.put("user", "deploy");
    map.put("password", "newPwd");
    map.put("portRange", "20000-30000");
    map.put("remotePath", "/data/app");

    SSHParams result = EnvironmentParamSupport.toSSHParams(map, existing);

    assertEquals("10.0.0.9", result.getSshIp());
    assertEquals(Integer.valueOf(2222), result.getSshPort());
    assertEquals("deploy", result.getUser());
    assertEquals("newPwd", result.getPassword());
    assertEquals("20000-30000", result.getPortRange());
    assertEquals("/data/app", result.getRemotePath());
  }

  @Test
  void toSSHParamsShouldKeepExistingValuesAndApplyDefaults() {
    SSHParams existing = ssh("oldIp", 2022, "oldUser", "oldPwd", "10000-20000", "/old");
    Map<String, Object> map = new HashMap<>();
    map.put("sshPort", "  ");
    map.put("password", "******");
    map.put("remotePath", "  ");

    SSHParams result = EnvironmentParamSupport.toSSHParams(map, existing);

    assertEquals("oldIp", result.getSshIp());
    assertEquals(Integer.valueOf(2022), result.getSshPort());
    assertEquals("oldUser", result.getUser());
    assertEquals("oldPwd", result.getPassword());
    assertEquals("10000-20000", result.getPortRange());
    assertEquals("/old", result.getRemotePath());

    SSHParams defaults = EnvironmentParamSupport.toSSHParams(null, null);
    assertNull(defaults.getSshIp());
    assertEquals(Integer.valueOf(22), defaults.getSshPort());
    assertNull(defaults.getUser());
    assertNull(defaults.getPassword());
    assertNull(defaults.getPortRange());
    assertEquals("/opt/app", defaults.getRemotePath());
  }

  @Test
  void toSSHParamsShouldClearPortRangeAndDefaultRemotePathWhenBlank() {
    SSHParams existing = ssh("oldIp", 22, "oldUser", "oldPwd", "10000-20000", " ");
    Map<String, Object> map = new HashMap<>();
    map.put("portRange", "");
    map.put("remotePath", " ");

    SSHParams result = EnvironmentParamSupport.toSSHParams(map, existing);

    assertNull(result.getPortRange());
    assertEquals("/opt/app", result.getRemotePath());
  }

  @Test
  void toSSHParamsShouldRejectNonNumericPort() {
    Map<String, Object> map = new HashMap<>();
    map.put("sshPort", "abc");
    ApiException exception = assertThrows(ApiException.class,
        () -> EnvironmentParamSupport.toSSHParams(map, null));
    assertEquals("Environment.000008", exception.getCode());
    assertEquals("环境连接参数不合法", exception.getMessage());
  }

  @Test
  void toPlainMapShouldMapK8sAndSshFieldsWithDefaults() {
    Map<String, Object> k8sMap = EnvironmentParamSupport.toPlainMap(
        k8s("api", "token", "repo", "secret", "ns"));
    assertEquals(Arrays.asList("apiService", "token", "repository", "secretName", "namespace"),
        new ArrayList<>(k8sMap.keySet()));
    assertEquals("api", k8sMap.get("apiService"));
    assertEquals("token", k8sMap.get("token"));
    assertEquals("repo", k8sMap.get("repository"));
    assertEquals("secret", k8sMap.get("secretName"));
    assertEquals("ns", k8sMap.get("namespace"));

    Map<String, Object> emptyK8s = EnvironmentParamSupport.toPlainMap(new K8SAccessParams());
    assertEquals("", emptyK8s.get("apiService"));
    assertEquals("", emptyK8s.get("token"));
    assertEquals("", emptyK8s.get("repository"));
    assertEquals("", emptyK8s.get("secretName"));
    assertEquals("", emptyK8s.get("namespace"));

    Map<String, Object> sshMap = EnvironmentParamSupport.toPlainMap(
        ssh("10.0.0.1", null, "root", null, null, null));
    assertEquals(Arrays.asList("sshIp", "sshPort", "user", "password", "portRange", "remotePath"),
        new ArrayList<>(sshMap.keySet()));
    assertEquals("10.0.0.1", sshMap.get("sshIp"));
    assertEquals(22, sshMap.get("sshPort"));
    assertEquals("root", sshMap.get("user"));
    assertEquals("", sshMap.get("password"));
    assertEquals("", sshMap.get("portRange"));
    assertEquals("", sshMap.get("remotePath"));

    Map<String, Object> fullSshMap = EnvironmentParamSupport.toPlainMap(
        ssh("10.0.0.1", 2200, "root", "pwd", "1000-2000", "/data"));
    assertEquals(2200, fullSshMap.get("sshPort"));
    assertEquals("pwd", fullSshMap.get("password"));

    EnvAccessParams unknown = new EnvAccessParams() {
    };
    assertTrue(EnvironmentParamSupport.toPlainMap(unknown).isEmpty());
    assertTrue(EnvironmentParamSupport.toPlainMap(null).isEmpty());
  }

  @Test
  void toMaskedMapShouldMaskTokenAndPasswordOnlyWhenPresent() {
    Map<String, Object> maskedK8s = EnvironmentParamSupport.toMaskedMap(
        k8s("api", "token", "repo", "secret", "ns"));
    assertEquals("******", maskedK8s.get("token"));
    assertEquals("******", EnvironmentParamSupport.SECRET_MASK);
    assertEquals("api", maskedK8s.get("apiService"));

    Map<String, Object> emptyTokenK8s = EnvironmentParamSupport.toMaskedMap(new K8SAccessParams());
    assertEquals("", emptyTokenK8s.get("token"));

    Map<String, Object> maskedSsh = EnvironmentParamSupport.toMaskedMap(
        ssh("10.0.0.1", 22, "root", "pwd", "1000-2000", "/data"));
    assertEquals("******", maskedSsh.get("password"));
    assertEquals("root", maskedSsh.get("user"));
    assertEquals(22, maskedSsh.get("sshPort"));

    Map<String, Object> blankPasswordSsh = EnvironmentParamSupport.toMaskedMap(
        ssh("10.0.0.1", 22, "root", "  ", null, null));
    assertEquals("", blankPasswordSsh.get("password"));
  }

  @Test
  void copyRegistriesShouldSkipNullAndCopyAllFields() {
    assertTrue(EnvironmentParamSupport.copyRegistries(null).isEmpty());

    RegistryConfig source = registry("nacos", "n1", "addr", "ns", "grp", "user", "pwd");
    List<RegistryConfig> copied = EnvironmentParamSupport.copyRegistries(
        Arrays.asList(null, source));
    assertEquals(1, copied.size());
    RegistryConfig copy = copied.get(0);
    assertNotSame(source, copy);
    assertEquals("nacos", copy.getType());
    assertEquals("n1", copy.getName());
    assertEquals("addr", copy.getServerAddr());
    assertEquals("ns", copy.getNamespace());
    assertEquals("grp", copy.getGroup());
    assertEquals("user", copy.getUsername());
    assertEquals("pwd", copy.getPassword());
    copy.setPassword("changed");
    assertEquals("pwd", source.getPassword());
  }

  @Test
  void maskRegistriesShouldMaskNonBlankPassword() {
    List<RegistryConfig> masked = EnvironmentParamSupport.maskRegistries(Arrays.asList(
        registry("NACOS", "n1", "addr1", null, null, null, "secret"),
        registry("NACOS", "n2", "addr2", null, null, null, "  "),
        registry("NACOS", "n3", "addr3", null, null, null, null)));

    assertEquals(3, masked.size());
    assertEquals("******", masked.get(0).getPassword());
    assertEquals("", masked.get(1).getPassword());
    assertEquals("", masked.get(2).getPassword());
    assertEquals("addr1", masked.get(0).getServerAddr());
  }

  @Test
  void normalizeRegistriesShouldReturnEmptyForNullAndSkipNullItems() {
    assertTrue(EnvironmentParamSupport.normalizeRegistries(null, null).isEmpty());
    List<RegistryConfig> result = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(null), null);
    assertTrue(result.isEmpty());
  }

  @Test
  void normalizeRegistriesShouldNormalizeTypeAndTrimFields() {
    RegistryConfig raw = registry(" nacos ", " n1 ", " 10.0.0.1:8848 ", " ns ", " grp ",
        " user ", "secret");
    List<RegistryConfig> result = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(raw), null);
    assertEquals(1, result.size());
    RegistryConfig config = result.get(0);
    assertEquals("NACOS", config.getType());
    assertEquals("n1", config.getName());
    assertEquals("10.0.0.1:8848", config.getServerAddr());
    assertEquals("ns", config.getNamespace());
    assertEquals("grp", config.getGroup());
    assertEquals("user", config.getUsername());
    assertEquals("secret", config.getPassword());

    RegistryConfig sparse = registry("zookeeper", null, " zk:2181 ", null, null, null, null);
    List<RegistryConfig> sparseResult = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(sparse), null);
    assertEquals("ZOOKEEPER", sparseResult.get(0).getType());
    assertEquals("zk:2181", sparseResult.get(0).getServerAddr());
    assertEquals("", sparseResult.get(0).getName());
    assertEquals("", sparseResult.get(0).getNamespace());
    assertEquals("", sparseResult.get(0).getGroup());
    assertEquals("", sparseResult.get(0).getUsername());
    assertEquals("", sparseResult.get(0).getPassword());
  }

  @Test
  void normalizeRegistriesShouldRejectInvalidTypeOrBlankServerAddr() {
    ApiException badType = assertThrows(ApiException.class,
        () -> EnvironmentParamSupport.normalizeRegistries(
            Collections.singletonList(registry("eureka", "n", "addr", null, null, null, null)),
            null));
    assertEquals("Environment.000008", badType.getCode());
    assertEquals("环境连接参数不合法", badType.getMessage());

    assertThrows(ApiException.class,
        () -> EnvironmentParamSupport.normalizeRegistries(
            Collections.singletonList(registry(null, "n", "addr", null, null, null, null)), null));
    assertThrows(ApiException.class,
        () -> EnvironmentParamSupport.normalizeRegistries(
            Collections.singletonList(registry("NACOS", "n", "  ", null, null, null, null)), null));
    assertThrows(ApiException.class,
        () -> EnvironmentParamSupport.normalizeRegistries(
            Collections.singletonList(registry("NACOS", "n", null, null, null, null, null)), null));
  }

  @Test
  void normalizeRegistriesShouldKeepPasswordBySameIndexTypeAndServerAddr() {
    RegistryConfig existing = registry("NACOS", "oldName", "addr1", "oldNs", "oldGrp", "u",
        "oldPwd");
    RegistryConfig incoming = registry("nacos", "newName", "addr1", "newNs", "newGrp", "u",
        "******");

    List<RegistryConfig> result = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(incoming), Collections.singletonList(existing));

    assertEquals("oldPwd", result.get(0).getPassword());
    assertEquals("newName", result.get(0).getName());
    assertEquals("newNs", result.get(0).getNamespace());
  }

  @Test
  void normalizeRegistriesShouldKeepPasswordByFullKeyMatchThenTypeAddrFallback() {
    RegistryConfig sameAddrOnly = registry("NACOS", "n0", "addr1", "ns-old", "grp-old", "u",
        "addrPwd");
    RegistryConfig fullMatch = registry("NACOS", "n1", "addr2", "ns", "grp", "u", "fullPwd");
    List<RegistryConfig> existing = Arrays.asList(sameAddrOnly, fullMatch);

    RegistryConfig incomingFull = registry("nacos", "n1", "addr2", "ns", "grp", "u", "");
    RegistryConfig incomingAddr = registry("nacos", "other", "addr1", "ns", "grp", "u", null);

    List<RegistryConfig> result = EnvironmentParamSupport.normalizeRegistries(
        Arrays.asList(incomingFull, incomingAddr), existing);

    assertEquals("fullPwd", result.get(0).getPassword());
    assertEquals("addrPwd", result.get(1).getPassword());
  }

  @Test
  void normalizeRegistriesShouldResetPasswordWhenNoExistingMatch() {
    RegistryConfig existing = registry("NACOS", "n1", "addr1", "ns", "grp", "u", "oldPwd");
    List<RegistryConfig> result = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(
            registry("ZOOKEEPER", "n1", "addr1", "ns", "grp", "u", "******")),
        Collections.singletonList(existing));
    assertEquals("", result.get(0).getPassword());

    List<RegistryConfig> noOld = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(registry("NACOS", "n1", "addr2", null, null, null, null)),
        Collections.singletonList(existing));
    assertEquals("", noOld.get(0).getPassword());

    RegistryConfig keepWithNullOld = registry("NACOS", "n1", "addr1", "ns2", "grp2", "u", "  ");
    RegistryConfig oldNullPwd = registry("NACOS", "n1", "addr1", null, null, null, null);
    List<RegistryConfig> nullOld = EnvironmentParamSupport.normalizeRegistries(
        Collections.singletonList(keepWithNullOld), Collections.singletonList(oldNullPwd));
    assertEquals("", nullOld.get(0).getPassword());
  }

  @Test
  void normalizeBasePathAndProjectRemotePathShouldNormalizeTrailingSlashes() {
    assertEquals("/opt/app", EnvironmentParamSupport.normalizeBasePath(null));
    assertEquals("/opt/app", EnvironmentParamSupport.normalizeBasePath("   "));
    assertEquals("/data/app", EnvironmentParamSupport.normalizeBasePath(" /data/app/// "));
    assertEquals("/", EnvironmentParamSupport.normalizeBasePath("/"));
    assertEquals("relative", EnvironmentParamSupport.normalizeBasePath("relative/"));
    assertEquals(EnvironmentParamSupport.DEFAULT_SSH_PATH,
        EnvironmentParamSupport.normalizeBasePath(""));
    assertEquals("/data/windy/dev", EnvironmentParamSupport.projectRemotePath("/data///", "dev"));
    assertEquals("/opt/app/windy/test", EnvironmentParamSupport.projectRemotePath(null, "test"));
  }

  private K8SAccessParams k8s(String apiService, String token, String repository,
      String secretName, String namespace) {
    K8SAccessParams params = new K8SAccessParams();
    params.setApiService(apiService);
    params.setToken(token);
    params.setRepository(repository);
    params.setSecretName(secretName);
    params.setNamespace(namespace);
    return params;
  }

  private SSHParams ssh(String sshIp, Integer sshPort, String user, String password,
      String portRange, String remotePath) {
    SSHParams params = new SSHParams();
    params.setSshIp(sshIp);
    params.setSshPort(sshPort);
    params.setUser(user);
    params.setPassword(password);
    params.setPortRange(portRange);
    params.setRemotePath(remotePath);
    return params;
  }

  private RegistryConfig registry(String type, String name, String serverAddr, String namespace,
      String group, String username, String password) {
    RegistryConfig config = new RegistryConfig();
    config.setType(type);
    config.setName(name);
    config.setServerAddr(serverAddr);
    config.setNamespace(namespace);
    config.setGroup(group);
    config.setUsername(username);
    config.setPassword(password);
    return config;
  }
}
