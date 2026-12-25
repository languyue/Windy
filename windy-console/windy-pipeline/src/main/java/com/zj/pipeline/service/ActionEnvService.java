package com.zj.pipeline.service;

import com.zj.common.id.UniqueIdService;
import com.zj.common.utils.SecretCipher;
import com.zj.contract.model.pipeline.ActionDefinition;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.pipeline.ActionEnvBO;
import com.zj.domain.entity.bo.pipeline.ActionEnvVarBO;
import com.zj.domain.entity.bo.pipeline.PipelineActionBO;
import com.zj.domain.repository.pipeline.IActionEnvCommandRepository;
import com.zj.domain.repository.pipeline.IPipelineActionQueryRepository;
import com.zj.pipeline.entity.dto.ActionEnvRequest;
import com.zj.pipeline.entity.dto.ActionEnvVariableRequest;
import com.zj.pipeline.entity.vo.ActionEnvVO;
import com.zj.pipeline.entity.vo.ActionEnvVariableVO;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Action 调用环境管理：环境的增删改查与变量维护，敏感变量加密落库、接口只返回掩码。
 *
 * @author guyuelan
 */
@Service
public class ActionEnvService {

  public static final String SECRET_MASK = "******";

  private static final String STATUS_PENDING = "PENDING";

  private static final String STATUS_AVAILABLE = "AVAILABLE";

  private static final String VARIABLE_KEY_PATTERN = "^[A-Za-z][A-Za-z0-9_]*$";

  private static final String BASE_URL_KEY = "baseUrl";

  private static final String BASE_URL_DESC = "接口基准地址";

  private final IActionEnvCommandRepository envRepository;

  private final IPipelineActionQueryRepository actionQueryRepository;

  private final UniqueIdService uniqueIdService;

  public ActionEnvService(IActionEnvCommandRepository envRepository,
      IPipelineActionQueryRepository actionQueryRepository, UniqueIdService uniqueIdService) {
    this.envRepository = envRepository;
    this.actionQueryRepository = actionQueryRepository;
    this.uniqueIdService = uniqueIdService;
  }

  public List<ActionEnvVO> getEnvs() {
    List<ActionEnvVO> result = new ArrayList<>();
    List<ActionEnvBO> envs = envRepository.getEnvs();
    if (Objects.isNull(envs)) {
      return result;
    }
    for (ActionEnvBO env : envs) {
      result.add(toVO(env));
    }
    return result;
  }

  public ActionEnvVO getEnv(String envId) {
    return toVO(requireEnv(envId));
  }

  public String createEnv(ActionEnvRequest request) {
    if (Objects.isNull(request)) {
      throw invalid("请填写调用环境信息");
    }
    String envName = trimToEmpty(request.getEnvName());
    String baseUrl = trimToEmpty(request.getBaseUrl());
    if (envName.isEmpty()) {
      throw invalid("环境名称不能为空");
    }
    if (baseUrl.isEmpty()) {
      throw invalid("基准地址不能为空");
    }
    requireUniqueName(envName, null);
    String envId = uniqueIdService.getUniqueId();
    ActionEnvBO env = new ActionEnvBO();
    env.setEnvId(envId);
    env.setEnvName(envName);
    env.setBaseUrl(baseUrl);
    env.setStatus(STATUS_PENDING);
    env.setRemark(trimToEmpty(request.getRemark()));
    envRepository.saveEnv(env);
    saveBaseUrlVariable(envId, baseUrl);
    return envId;
  }

  public Boolean updateEnv(String envId, ActionEnvRequest request) {
    ActionEnvBO existing = requireEnv(envId);
    if (Objects.isNull(request)) {
      throw invalid("请填写调用环境信息");
    }
    String envName = trimToEmpty(request.getEnvName());
    String baseUrl = trimToEmpty(request.getBaseUrl());
    if (envName.isEmpty()) {
      throw invalid("环境名称不能为空");
    }
    if (baseUrl.isEmpty()) {
      throw invalid("基准地址不能为空");
    }
    requireUniqueName(envName, envId);
    boolean baseUrlChanged = !Objects.equals(baseUrl, existing.getBaseUrl());
    ActionEnvBO update = new ActionEnvBO();
    update.setEnvId(envId);
    update.setEnvName(envName);
    update.setBaseUrl(baseUrl);
    update.setRemark(Objects.isNull(request.getRemark()) ? existing.getRemark()
        : request.getRemark().trim());
    if (baseUrlChanged) {
      //基准地址变化后需要重新连接测试
      update.setStatus(STATUS_PENDING);
    }
    Boolean saved = envRepository.updateEnv(update);
    if (baseUrlChanged) {
      syncBaseUrlVariable(envId, baseUrl);
    }
    return saved;
  }

  public Boolean deleteEnv(String envId) {
    requireEnv(envId);
    if (isEnvInUse(envId)) {
      throw new ApiException(ErrorCode.ACTION_ENV_IN_USE);
    }
    envRepository.deleteVariablesByEnvId(envId);
    return envRepository.deleteEnv(envId);
  }

  public String createVariable(String envId, ActionEnvVariableRequest request) {
    requireEnv(envId);
    if (Objects.isNull(request)) {
      throw invalid("请填写变量信息");
    }
    String key = trimToEmpty(request.getKey());
    if (key.isEmpty()) {
      throw invalid("变量名不能为空");
    }
    if (!key.matches(VARIABLE_KEY_PATTERN)) {
      throw invalid("变量名需以字母开头，仅含字母、数字、下划线");
    }
    if (Objects.nonNull(envRepository.getVariableByKey(envId, key))) {
      throw new ApiException(ErrorCode.ACTION_ENV_VARIABLE_DUPLICATE);
    }
    boolean secret = Boolean.TRUE.equals(request.getSecret());
    String value = request.getValue();
    if (secret && isBlank(value)) {
      throw invalid("敏感变量值不能为空");
    }
    String plainValue = defaultString(value);
    ActionEnvVarBO variable = new ActionEnvVarBO();
    variable.setVariableId(uniqueIdService.getUniqueId());
    variable.setEnvId(envId);
    variable.setVarKey(key);
    variable.setVarValue(secret ? SecretCipher.encrypt(plainValue) : plainValue);
    variable.setIsSecret(secret ? 1 : 0);
    variable.setDescription(resolveDescription(request));
    envRepository.saveVariable(variable);
    return variable.getVariableId();
  }

  public Boolean updateVariable(String envId, String variableId,
      ActionEnvVariableRequest request) {
    requireEnv(envId);
    if (Objects.isNull(request)) {
      throw invalid("请填写变量信息");
    }
    ActionEnvVarBO existing = findVariable(envId, variableId);
    if (Objects.isNull(existing)) {
      throw invalid("调用环境变量不存在");
    }
    String key = existing.getVarKey();
    String incomingKey = trimToEmpty(request.getKey());
    if (!incomingKey.isEmpty() && !incomingKey.equals(key)) {
      if (!incomingKey.matches(VARIABLE_KEY_PATTERN)) {
        throw invalid("变量名需以字母开头，仅含字母、数字、下划线");
      }
      if (Objects.nonNull(envRepository.getVariableByKey(envId, incomingKey))) {
        throw new ApiException(ErrorCode.ACTION_ENV_VARIABLE_DUPLICATE);
      }
      key = incomingKey;
    }
    boolean oldSecret = Objects.equals(existing.getIsSecret(), 1);
    boolean newSecret = Objects.isNull(request.getSecret()) ? oldSecret : request.getSecret();
    String incoming = request.getValue();
    String plainValue;
    if (Objects.isNull(incoming) || SECRET_MASK.equals(incoming.trim())
        || (isBlank(incoming) && oldSecret)) {
      plainValue = oldSecret ? SecretCipher.decrypt(existing.getVarValue())
          : existing.getVarValue();
    } else {
      plainValue = incoming;
    }
    ActionEnvVarBO update = new ActionEnvVarBO();
    update.setVariableId(variableId);
    update.setEnvId(envId);
    update.setVarKey(key);
    update.setIsSecret(newSecret ? 1 : 0);
    update.setVarValue(newSecret ? SecretCipher.encrypt(defaultString(plainValue)) : plainValue);
    String desc = resolveNullableDescription(request);
    if (Objects.nonNull(desc)) {
      update.setDescription(desc);
    }
    return envRepository.updateVariable(update);
  }

  public Boolean deleteVariable(String envId, String variableId) {
    requireEnv(envId);
    ActionEnvVarBO existing = findVariable(envId, variableId);
    if (Objects.isNull(existing)) {
      throw invalid("调用环境变量不存在");
    }
    return envRepository.deleteVariable(envId, variableId);
  }

  /**
   * 连接测试通过后标记环境可用
   */
  public void markAvailable(String envId) {
    ActionEnvBO env = envRepository.getEnv(envId);
    if (Objects.isNull(env) || STATUS_AVAILABLE.equals(env.getStatus())) {
      return;
    }
    ActionEnvBO update = new ActionEnvBO();
    update.setEnvId(envId);
    update.setStatus(STATUS_AVAILABLE);
    envRepository.updateEnv(update);
  }

  private void requireUniqueName(String envName, String excludeEnvId) {
    List<ActionEnvBO> envs = envRepository.getEnvs();
    if (Objects.isNull(envs)) {
      return;
    }
    for (ActionEnvBO env : envs) {
      if (Objects.isNull(env) || Objects.equals(env.getEnvId(), excludeEnvId)) {
        continue;
      }
      if (envName.equalsIgnoreCase(trimToEmpty(env.getEnvName()))) {
        throw new ApiException(ErrorCode.ACTION_ENV_NAME_DUPLICATE);
      }
    }
  }

  private boolean isEnvInUse(String envId) {
    List<PipelineActionBO> actions = actionQueryRepository.getAllActions();
    if (Objects.isNull(actions)) {
      return false;
    }
    for (PipelineActionBO action : actions) {
      if (Objects.isNull(action)) {
        continue;
      }
      ActionDefinition definition = action.getDefinition();
      if (Objects.nonNull(definition) && envId.equals(trimToEmpty(definition.getEnvId()))) {
        return true;
      }
    }
    return false;
  }

  private void saveBaseUrlVariable(String envId, String baseUrl) {
    ActionEnvVarBO variable = new ActionEnvVarBO();
    variable.setVariableId(uniqueIdService.getUniqueId());
    variable.setEnvId(envId);
    variable.setVarKey(BASE_URL_KEY);
    variable.setVarValue(baseUrl);
    variable.setIsSecret(0);
    variable.setDescription(BASE_URL_DESC);
    envRepository.saveVariable(variable);
  }

  private void syncBaseUrlVariable(String envId, String baseUrl) {
    ActionEnvVarBO existing = envRepository.getVariableByKey(envId, BASE_URL_KEY);
    if (Objects.isNull(existing)) {
      saveBaseUrlVariable(envId, baseUrl);
      return;
    }
    ActionEnvVarBO update = new ActionEnvVarBO();
    update.setVariableId(existing.getVariableId());
    update.setEnvId(envId);
    update.setVarKey(BASE_URL_KEY);
    update.setVarValue(baseUrl);
    update.setIsSecret(0);
    update.setDescription(isBlank(existing.getDescription()) ? BASE_URL_DESC
        : existing.getDescription());
    envRepository.updateVariable(update);
  }

  private ActionEnvVarBO findVariable(String envId, String variableId) {
    if (isBlank(variableId)) {
      return null;
    }
    List<ActionEnvVarBO> variables = envRepository.getVariables(envId);
    if (Objects.isNull(variables)) {
      return null;
    }
    for (ActionEnvVarBO variable : variables) {
      if (Objects.nonNull(variable) && variableId.equals(variable.getVariableId())) {
        return variable;
      }
    }
    return null;
  }

  private ActionEnvBO requireEnv(String envId) {
    if (isBlank(envId)) {
      throw new ApiException(ErrorCode.ACTION_ENV_NOT_FOUND);
    }
    ActionEnvBO env = envRepository.getEnv(envId.trim());
    if (Objects.isNull(env)) {
      throw new ApiException(ErrorCode.ACTION_ENV_NOT_FOUND);
    }
    return env;
  }

  private ActionEnvVO toVO(ActionEnvBO env) {
    ActionEnvVO vo = new ActionEnvVO();
    vo.setEnvId(env.getEnvId());
    vo.setEnvName(env.getEnvName());
    vo.setBaseUrl(env.getBaseUrl());
    vo.setStatus(env.getStatus());
    vo.setRemark(env.getRemark());
    vo.setCreateTime(env.getCreateTime());
    vo.setUpdateTime(env.getUpdateTime());
    List<ActionEnvVariableVO> variables = new ArrayList<>();
    List<ActionEnvVarBO> envVariables = envRepository.getVariables(env.getEnvId());
    if (Objects.nonNull(envVariables)) {
      for (ActionEnvVarBO variable : envVariables) {
        variables.add(toVariableVO(variable));
      }
    }
    vo.setVariables(variables);
    return vo;
  }

  private ActionEnvVariableVO toVariableVO(ActionEnvVarBO variable) {
    boolean secret = Objects.equals(variable.getIsSecret(), 1);
    ActionEnvVariableVO vo = new ActionEnvVariableVO();
    vo.setVariableId(variable.getVariableId());
    vo.setKey(variable.getVarKey());
    vo.setSecret(secret);
    vo.setValue(secret ? null : variable.getVarValue());
    vo.setMask(secret ? SECRET_MASK : null);
    vo.setDesc(variable.getDescription());
    vo.setDescription(variable.getDescription());
    return vo;
  }

  private static String resolveDescription(ActionEnvVariableRequest request) {
    String desc = resolveNullableDescription(request);
    return Objects.isNull(desc) ? "" : desc;
  }

  private static String resolveNullableDescription(ActionEnvVariableRequest request) {
    String desc = Objects.nonNull(request.getDesc()) ? request.getDesc() : request.getDescription();
    return Objects.isNull(desc) ? null : desc.trim();
  }

  private static ApiException invalid(String message) {
    return new ApiException(ErrorCode.ACTION_ENV_VARIABLE_INVALID, message);
  }

  private static boolean isBlank(String value) {
    return Objects.isNull(value) || value.trim().isEmpty();
  }

  private static String trimToEmpty(String value) {
    return Objects.isNull(value) ? "" : value.trim();
  }

  private static String defaultString(String value) {
    return Objects.isNull(value) ? "" : value;
  }
}
