package com.zj.service.service;

import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.SecretCipher;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.entity.bo.service.EnvironmentVariableBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.VariableSource;
import com.zj.domain.repository.service.IEnvironmentMemberQueryRepository;
import com.zj.domain.repository.service.IEnvironmentQueryRepository;
import com.zj.domain.repository.service.IEnvironmentVariableCommandRepository;
import com.zj.domain.service.service.EnvironmentDomainService;
import com.zj.service.entity.EnvironmentVariableRequest;
import com.zj.service.entity.EnvironmentVariableVO;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 环境变量管理：项目环境继承基线变量并支持覆盖，敏感值加密落库与脱敏返回。
 */
@Service
public class EnvironmentVariableService {

  private final IEnvironmentVariableCommandRepository variableRepository;

  private final IEnvironmentQueryRepository environmentRepository;

  private final IEnvironmentMemberQueryRepository memberRepository;

  private final EnvironmentDomainService domainService;

  private final EnvironmentAccessHelper accessHelper;

  private final UniqueIdService uniqueIdService;

  public EnvironmentVariableService(IEnvironmentVariableCommandRepository variableRepository,
      IEnvironmentQueryRepository environmentRepository,
      IEnvironmentMemberQueryRepository memberRepository, EnvironmentDomainService domainService,
      EnvironmentAccessHelper accessHelper, UniqueIdService uniqueIdService) {
    this.variableRepository = variableRepository;
    this.environmentRepository = environmentRepository;
    this.memberRepository = memberRepository;
    this.domainService = domainService;
    this.accessHelper = accessHelper;
    this.uniqueIdService = uniqueIdService;
  }

  public List<EnvironmentVariableVO> listVariables(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    DeployEnvironmentBO env = requireEnv(envId);
    boolean editable = canManage(env, userId)
        && !Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType());
    List<EnvironmentVariableVO> result = new ArrayList<>();
    List<EnvironmentVariableBO> ownList = variableRepository.getVariablesByEnvId(envId);
    Map<String, EnvironmentVariableBO> ownByKey = new LinkedHashMap<>();
    for (EnvironmentVariableBO own : ownList) {
      ownByKey.put(own.getVarKey(), own);
    }
    if (Objects.equals(env.getEnvCategory(), EnvCategory.PROJECT.getType())
        && StringUtils.isNotBlank(env.getBaselineEnvId())) {
      DeployEnvironmentBO baseline = environmentRepository.getEnvironment(env.getBaselineEnvId());
      if (Objects.nonNull(baseline)) {
        Set<String> baselineKeys = new HashSet<>();
        for (EnvironmentVariableBO baseVar : variableRepository.getVariablesByEnvId(
            baseline.getEnvId())) {
          baselineKeys.add(baseVar.getVarKey());
          EnvironmentVariableBO own = ownByKey.get(baseVar.getVarKey());
          if (Objects.nonNull(own)) {
            result.add(toVO(own, VariableSource.OVERRIDE.getType(), editable));
          } else {
            result.add(toVO(baseVar, VariableSource.INHERITED.getType(), false));
          }
        }
        for (EnvironmentVariableBO own : ownList) {
          if (!baselineKeys.contains(own.getVarKey())) {
            result.add(toVO(own, VariableSource.OWN.getType(), editable));
          }
        }
        return result;
      }
    }
    for (EnvironmentVariableBO own : ownList) {
      result.add(toVO(own, VariableSource.OWN.getType(), editable));
    }
    return result;
  }

  public Boolean createVariable(String envId, EnvironmentVariableRequest request) {
    if (Objects.isNull(request)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    DeployEnvironmentBO env = requireEnv(envId);
    requireManage(env, accessHelper.requireCurrentUserId());
    requireNotArchived(env);
    String varKey = request.getVarKey() == null ? null : request.getVarKey().trim();
    domainService.validateVariableKey(varKey);
    if (StringUtils.isBlank(request.getVarValue())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    if (Objects.nonNull(variableRepository.getVariableByKey(envId, varKey))) {
      throw new ApiException(ErrorCode.ENVIRONMENT_VARIABLE_KEY_DUPLICATE);
    }
    boolean secret = Boolean.TRUE.equals(request.getIsSecret());
    EnvironmentVariableBO variable = new EnvironmentVariableBO();
    variable.setVariableId(uniqueIdService.getUniqueId());
    variable.setEnvId(envId);
    variable.setVarKey(varKey);
    variable.setVarValue(secret ? SecretCipher.encrypt(request.getVarValue())
        : request.getVarValue());
    variable.setIsSecret(secret ? 1 : 0);
    variable.setDescription(request.getDescription() == null ? "" : request.getDescription().trim());
    return variableRepository.saveVariable(variable);
  }

  public Boolean updateVariable(String envId, String variableId,
      EnvironmentVariableRequest request) {
    if (Objects.isNull(request)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    DeployEnvironmentBO env = requireEnv(envId);
    requireManage(env, accessHelper.requireCurrentUserId());
    requireNotArchived(env);
    EnvironmentVariableBO existing = variableRepository.getVariable(envId, variableId);
    if (Objects.isNull(existing)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_VARIABLE_NOT_EXIST);
    }
    EnvironmentVariableBO update = new EnvironmentVariableBO();
    update.setVariableId(variableId);
    update.setEnvId(envId);
    String varKey = existing.getVarKey();
    if (StringUtils.isNotBlank(request.getVarKey())
        && !Objects.equals(request.getVarKey().trim(), existing.getVarKey())) {
      String newKey = request.getVarKey().trim();
      domainService.validateVariableKey(newKey);
      if (Objects.nonNull(variableRepository.getVariableByKey(envId, newKey))) {
        throw new ApiException(ErrorCode.ENVIRONMENT_VARIABLE_KEY_DUPLICATE);
      }
      varKey = newKey;
    }
    update.setVarKey(varKey);
    boolean oldSecret = Objects.equals(existing.getIsSecret(), 1);
    boolean newSecret = Objects.isNull(request.getIsSecret()) ? oldSecret : request.getIsSecret();
    String incoming = request.getVarValue();
    String plainValue;
    if (Objects.isNull(incoming) || EnvironmentParamSupport.SECRET_MASK.equals(incoming.trim())
        || (StringUtils.isBlank(incoming) && oldSecret)) {
      plainValue = oldSecret ? SecretCipher.decrypt(existing.getVarValue())
          : existing.getVarValue();
    } else {
      plainValue = incoming;
    }
    update.setVarValue(newSecret ? SecretCipher.encrypt(StringUtils.defaultString(plainValue))
        : plainValue);
    update.setIsSecret(newSecret ? 1 : 0);
    update.setDescription(Objects.isNull(request.getDescription())
        ? existing.getDescription() : request.getDescription().trim());
    return variableRepository.updateVariable(update);
  }

  public Boolean deleteVariable(String envId, String variableId) {
    DeployEnvironmentBO env = requireEnv(envId);
    requireManage(env, accessHelper.requireCurrentUserId());
    requireNotArchived(env);
    EnvironmentVariableBO existing = variableRepository.getVariable(envId, variableId);
    if (Objects.isNull(existing)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_VARIABLE_NOT_EXIST);
    }
    return variableRepository.deleteVariable(envId, variableId);
  }

  private EnvironmentVariableVO toVO(EnvironmentVariableBO variable, Integer source,
      boolean editable) {
    EnvironmentVariableVO vo = new EnvironmentVariableVO();
    vo.setVariableId(variable.getVariableId());
    vo.setVarKey(variable.getVarKey());
    boolean secret = Objects.equals(variable.getIsSecret(), 1);
    vo.setIsSecret(secret);
    vo.setVarValue(secret ? EnvironmentParamSupport.SECRET_MASK : variable.getVarValue());
    vo.setDescription(variable.getDescription());
    vo.setSource(source);
    vo.setEditable(editable);
    return vo;
  }

  private DeployEnvironmentBO requireEnv(String envId) {
    if (StringUtils.isBlank(envId)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NOT_EXIST);
    }
    DeployEnvironmentBO env = environmentRepository.getEnvironment(envId);
    if (Objects.isNull(env)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NOT_EXIST);
    }
    return env;
  }

  private void requireNotArchived(DeployEnvironmentBO env) {
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
  }

  private boolean canManage(DeployEnvironmentBO env, String userId) {
    List<EnvironmentMemberBO> members = memberRepository.getMembersByEnvId(env.getEnvId());
    return domainService.canManage(env, members, userId, accessHelper.isAdmin(userId));
  }

  private void requireManage(DeployEnvironmentBO env, String userId) {
    if (!canManage(env, userId)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
  }
}
