package com.zj.infrastructure.repository.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.common.utils.OrikaUtil;
import com.zj.common.utils.SecretCipher;
import com.zj.contract.model.pipeline.EnvAccessParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.json.ContractJson;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.repository.service.IEnvironmentCommandRepository;
import com.zj.infrastructure.entity.po.service.DeployEnvironment;
import com.zj.infrastructure.mapper.service.EnvironmentMapper;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

@Repository
public class EnvironmentRepository extends
    ServiceImpl<EnvironmentMapper, DeployEnvironment> implements IEnvironmentCommandRepository {

  @Override
  public PageSize<DeployEnvironmentBO> getEnvPage(Integer category, boolean includeArchived,
      Integer page, Integer size, String name) {
    LambdaQueryWrapper<DeployEnvironment> wrapper = Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(Objects.nonNull(category), DeployEnvironment::getEnvCategory, category)
        .ne(!includeArchived, DeployEnvironment::getEnvStatus, EnvStatus.ARCHIVED.getType())
        .like(StringUtils.isNotBlank(name), DeployEnvironment::getEnvName, name)
        .orderByDesc(DeployEnvironment::getUpdateTime);
    Page<DeployEnvironment> environmentPage = page(new Page<>(page, size), wrapper);
    PageSize<DeployEnvironmentBO> envPage = new PageSize<>();
    envPage.setTotal(environmentPage.getTotal());
    envPage.setData(environmentPage.getRecords().stream()
        .map(this::convertEnvironmentBO).collect(Collectors.toList()));
    return envPage;
  }

  @Override
  public Boolean createEnvironment(DeployEnvironmentBO deployEnvironment) {
    DeployEnvironment environment = convertEnvironment(deployEnvironment);
    long dateNow = System.currentTimeMillis();
    environment.setCreateTime(dateNow);
    environment.setUpdateTime(dateNow);
    return save(environment);
  }

  @Override
  public Boolean updateEnvironment(DeployEnvironmentBO deployEnvironment) {
    DeployEnvironment environment = convertEnvironment(deployEnvironment);
    environment.setUpdateTime(System.currentTimeMillis());
    return update(environment, Wrappers.lambdaUpdate(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvId, environment.getEnvId()));
  }

  @Override
  public Boolean deleteEnvironment(String envId) {
    return remove(
        Wrappers.lambdaQuery(DeployEnvironment.class).eq(DeployEnvironment::getEnvId, envId));
  }

  @Override
  public DeployEnvironmentBO getEnvironment(String envId) {
    DeployEnvironment environment = getOne(
        Wrappers.lambdaQuery(DeployEnvironment.class).eq(DeployEnvironment::getEnvId, envId), false);
    return convertEnvironmentBO(environment);
  }

  @Override
  public List<DeployEnvironmentBO> getSelectableEnvs() {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvStatus, EnvStatus.ACTIVE.getType())
        .in(DeployEnvironment::getEnvCategory, EnvCategory.UNIFIED.getType(),
            EnvCategory.PROJECT.getType()));
    return environments.stream().map(this::convertEnvironmentBO).collect(Collectors.toList());
  }

  @Override
  public List<DeployEnvironmentBO> getUnifiedActiveEnvs() {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvCategory, EnvCategory.UNIFIED.getType())
        .eq(DeployEnvironment::getEnvStatus, EnvStatus.ACTIVE.getType()));
    return environments.stream().map(this::convertEnvironmentBO).collect(Collectors.toList());
  }

  @Override
  public DeployEnvironmentBO getUnArchivedEnvByName(String envName) {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvName, envName)
        .ne(DeployEnvironment::getEnvStatus, EnvStatus.ARCHIVED.getType()));
    return environments.stream().findFirst().map(this::convertEnvironmentBO).orElse(null);
  }

  @Override
  public DeployEnvironmentBO getEnvByCode(String envCode) {
    DeployEnvironment environment = getOne(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvCode, envCode), false);
    return convertEnvironmentBO(environment);
  }

  @Override
  public List<DeployEnvironmentBO> getProjectsByBaseline(String baselineEnvId) {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getBaselineEnvId, baselineEnvId)
        .eq(DeployEnvironment::getEnvCategory, EnvCategory.PROJECT.getType())
        .ne(DeployEnvironment::getEnvStatus, EnvStatus.ARCHIVED.getType()));
    return environments.stream().map(this::convertEnvironmentBO).collect(Collectors.toList());
  }

  @Override
  public List<DeployEnvironmentBO> getExpiredProjects(long now) {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvCategory, EnvCategory.PROJECT.getType())
        .ne(DeployEnvironment::getEnvStatus, EnvStatus.ARCHIVED.getType())
        .isNotNull(DeployEnvironment::getExpireAt)
        .le(DeployEnvironment::getExpireAt, now));
    return environments.stream().map(this::convertEnvironmentBO).collect(Collectors.toList());
  }

  @Override
  public List<DeployEnvironmentBO> getAllUnArchivedProjects() {
    List<DeployEnvironment> environments = list(Wrappers.lambdaQuery(DeployEnvironment.class)
        .eq(DeployEnvironment::getEnvCategory, EnvCategory.PROJECT.getType())
        .ne(DeployEnvironment::getEnvStatus, EnvStatus.ARCHIVED.getType()));
    return environments.stream().map(this::convertEnvironmentBO).collect(Collectors.toList());
  }

  private DeployEnvironmentBO convertEnvironmentBO(DeployEnvironment environment) {
    if (Objects.isNull(environment)) {
      return null;
    }
    DeployEnvironmentBO environmentBO = OrikaUtil.convert(environment, DeployEnvironmentBO.class);
    environmentBO.setAccessParams(
        decryptAccessParams(readAccessParams(environment.getEnvParams(), environment.getEnvType())));
    environmentBO.setRegistryConfigs(
        decryptRegistryConfigs(readRegistryConfigs(environment.getRegistryList())));
    return environmentBO;
  }

  private DeployEnvironment convertEnvironment(DeployEnvironmentBO environmentBO) {
    DeployEnvironment environment = OrikaUtil.convert(environmentBO, DeployEnvironment.class);
    EnvAccessParams accessParams = environmentBO.getAccessParams();
    // 保留 null 语义：MyBatis-Plus 更新时忽略 null 字段，不会被写成字符串 "null"
    environment.setEnvParams(
        Objects.isNull(accessParams) ? null : ContractJson.write(encryptAccessParams(accessParams)));
    List<RegistryConfig> registryConfigs = environmentBO.getRegistryConfigs();
    environment.setRegistryList(
        Objects.isNull(registryConfigs) ? null
            : ContractJson.write(encryptRegistryConfigs(registryConfigs)));
    return environment;
  }

  /**
   * envParams 是异构列：K8S 环境存集群参数，SSH 环境存主机参数，按 envType 还原成对应对象
   */
  private EnvAccessParams readAccessParams(String envParams, Integer envType) {
    if (Objects.isNull(envParams) || envParams.trim().isEmpty()) {
      return null;
    }
    if (Objects.equals(envType, EnvType.K8S.getType())) {
      return ContractJson.read(envParams, K8SAccessParams.class);
    }
    if (Objects.equals(envType, EnvType.SSH.getType())) {
      return ContractJson.read(envParams, SSHParams.class);
    }
    return null;
  }

  private List<RegistryConfig> readRegistryConfigs(String registryList) {
    if (Objects.isNull(registryList) || registryList.trim().isEmpty()) {
      return new ArrayList<>();
    }
    try {
      List<RegistryConfig> configs = ContractJson.readList(registryList, RegistryConfig.class);
      return Objects.isNull(configs) ? new ArrayList<>() : configs;
    } catch (Exception e) {
      return new ArrayList<>();
    }
  }

  /**
   * 敏感连接口令落库前加密，业务层与部署执行器拿到的始终是明文
   */
  private EnvAccessParams encryptAccessParams(EnvAccessParams accessParams) {
    if (accessParams instanceof SSHParams) {
      SSHParams copy = OrikaUtil.convert(accessParams, SSHParams.class);
      if (StringUtils.isNotBlank(copy.getPassword())) {
        copy.setPassword(SecretCipher.encrypt(copy.getPassword()));
      }
      return copy;
    }
    if (accessParams instanceof K8SAccessParams) {
      K8SAccessParams copy = OrikaUtil.convert(accessParams, K8SAccessParams.class);
      if (StringUtils.isNotBlank(copy.getToken())) {
        copy.setToken(SecretCipher.encrypt(copy.getToken()));
      }
      return copy;
    }
    return accessParams;
  }

  private EnvAccessParams decryptAccessParams(EnvAccessParams accessParams) {
    if (accessParams instanceof SSHParams) {
      SSHParams copy = OrikaUtil.convert(accessParams, SSHParams.class);
      if (StringUtils.isNotBlank(copy.getPassword())) {
        copy.setPassword(SecretCipher.decrypt(copy.getPassword()));
      }
      return copy;
    }
    if (accessParams instanceof K8SAccessParams) {
      K8SAccessParams copy = OrikaUtil.convert(accessParams, K8SAccessParams.class);
      if (StringUtils.isNotBlank(copy.getToken())) {
        copy.setToken(SecretCipher.decrypt(copy.getToken()));
      }
      return copy;
    }
    return accessParams;
  }

  private List<RegistryConfig> encryptRegistryConfigs(List<RegistryConfig> configs) {
    List<RegistryConfig> result = new ArrayList<>();
    if (Objects.isNull(configs)) {
      return result;
    }
    for (RegistryConfig config : configs) {
      if (Objects.isNull(config)) {
        continue;
      }
      RegistryConfig copy = OrikaUtil.convert(config, RegistryConfig.class);
      if (StringUtils.isNotBlank(copy.getPassword())) {
        copy.setPassword(SecretCipher.encrypt(copy.getPassword()));
      }
      result.add(copy);
    }
    return result;
  }

  private List<RegistryConfig> decryptRegistryConfigs(List<RegistryConfig> configs) {
    List<RegistryConfig> result = new ArrayList<>();
    if (Objects.isNull(configs)) {
      return result;
    }
    for (RegistryConfig config : configs) {
      if (Objects.isNull(config)) {
        continue;
      }
      RegistryConfig copy = OrikaUtil.convert(config, RegistryConfig.class);
      if (StringUtils.isNotBlank(copy.getPassword())) {
        copy.setPassword(SecretCipher.decrypt(copy.getPassword()));
      }
      result.add(copy);
    }
    return result;
  }
}
