package com.zj.service.service;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.pipeline.EnvAccessParams;
import com.zj.contract.model.pipeline.K8SAccessParams;
import com.zj.contract.model.pipeline.RegistryConfig;
import com.zj.contract.model.pipeline.SSHParams;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.auth.UserBO;
import com.zj.domain.entity.bo.pipeline.PipelineNodeBO;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentAppBO;
import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.entity.bo.service.EnvironmentRenewLogBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvLevel;
import com.zj.domain.entity.enums.EnvMemberRole;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.enums.FallbackMode;
import com.zj.domain.entity.enums.HealthStatus;
import com.zj.domain.repository.pipeline.IPipelineNodeQueryRepository;
import com.zj.domain.repository.service.IEnvironmentAppCommandRepository;
import com.zj.domain.repository.service.IEnvironmentCommandRepository;
import com.zj.domain.repository.service.IEnvironmentDeployRecordCommandRepository;
import com.zj.domain.repository.service.IEnvironmentMemberCommandRepository;
import com.zj.domain.repository.service.IEnvironmentRenewLogCommandRepository;
import com.zj.domain.repository.service.IEnvironmentVariableCommandRepository;
import com.zj.domain.service.service.EnvironmentDomainService;
import com.zj.service.entity.EnvironmentAppVO;
import com.zj.service.entity.EnvironmentCheckRequest;
import com.zj.service.entity.EnvironmentCheckResult;
import com.zj.service.entity.EnvironmentMemberRequest;
import com.zj.service.entity.EnvironmentMemberVO;
import com.zj.service.entity.EnvironmentRenewRequest;
import com.zj.service.entity.EnvironmentSaveRequest;
import com.zj.service.entity.EnvironmentStatusRequest;
import com.zj.service.entity.EnvironmentVO;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Service;

/**
 * 环境管理：统一环境与项目环境的创建、编辑、状态流转、续期归档、健康检测、兜底刷新与已部署应用查询。
 */
@Slf4j
@Service
public class EnvironmentService {

  private static final long DEFAULT_EXPIRE_DAYS_MILLIS = 30L * 24 * 60 * 60 * 1000;

  private static final int MAX_NAME_LENGTH = 50;

  private static final int MAX_TEXT_LENGTH = 500;

  private static final int MAX_REASON_LENGTH = 200;

  private static final String DEPLOY_ENV_PARAM_KEY = "envId";

  private final IEnvironmentCommandRepository environmentRepository;

  private final IEnvironmentMemberCommandRepository memberRepository;

  private final IEnvironmentVariableCommandRepository variableRepository;

  private final IEnvironmentAppCommandRepository appRepository;

  private final IEnvironmentDeployRecordCommandRepository recordRepository;

  private final IEnvironmentRenewLogCommandRepository renewLogRepository;

  private final IPipelineNodeQueryRepository pipelineNodeRepository;

  private final EnvironmentDomainService domainService;

  private final UniqueIdService uniqueIdService;

  private final EnvironmentAccessHelper accessHelper;

  private final EnvironmentProvisionService provisionService;

  private final EnvironmentFallbackService fallbackService;

  private final EnvironmentCheckService checkService;

  private final IMasterCommand masterCommand;

  public EnvironmentService(IEnvironmentCommandRepository environmentRepository,
      IEnvironmentMemberCommandRepository memberRepository,
      IEnvironmentVariableCommandRepository variableRepository,
      IEnvironmentAppCommandRepository appRepository,
      IEnvironmentDeployRecordCommandRepository recordRepository,
      IEnvironmentRenewLogCommandRepository renewLogRepository,
      IPipelineNodeQueryRepository pipelineNodeRepository, EnvironmentDomainService domainService,
      UniqueIdService uniqueIdService, EnvironmentAccessHelper accessHelper,
      EnvironmentProvisionService provisionService, EnvironmentFallbackService fallbackService,
      EnvironmentCheckService checkService, IMasterCommand masterCommand) {
    this.environmentRepository = environmentRepository;
    this.memberRepository = memberRepository;
    this.variableRepository = variableRepository;
    this.appRepository = appRepository;
    this.recordRepository = recordRepository;
    this.renewLogRepository = renewLogRepository;
    this.pipelineNodeRepository = pipelineNodeRepository;
    this.domainService = domainService;
    this.uniqueIdService = uniqueIdService;
    this.accessHelper = accessHelper;
    this.provisionService = provisionService;
    this.fallbackService = fallbackService;
    this.checkService = checkService;
    this.masterCommand = masterCommand;
  }

  public PageSize<EnvironmentVO> getEnvironments(Integer category, Boolean includeArchived,
      Integer page, Integer size, String name) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    PageSize<DeployEnvironmentBO> envPage = environmentRepository.getEnvPage(category,
        Boolean.TRUE.equals(includeArchived), page == null ? 1 : page, size == null ? 10 : size,
        name);
    List<DeployEnvironmentBO> envs = envPage == null || envPage.getData() == null
        ? Collections.emptyList() : envPage.getData();
    PageSize<EnvironmentVO> result = new PageSize<>(assembleVOs(envs, userId, admin));
    result.setTotal(envPage == null ? 0L : envPage.getTotal());
    return result;
  }

  public List<EnvironmentVO> getSelectableEnvs() {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    return assembleVOs(environmentRepository.getSelectableEnvs(), userId, admin);
  }

  public List<EnvironmentVO> getUnifiedEnvs() {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    List<DeployEnvironmentBO> unifiedEnvs = environmentRepository.getUnifiedActiveEnvs();
    if (Objects.isNull(unifiedEnvs) || unifiedEnvs.isEmpty()) {
      return new ArrayList<>();
    }
    List<DeployEnvironmentBO> developEnvs = new ArrayList<>();
    for (DeployEnvironmentBO env : unifiedEnvs) {
      if (Objects.nonNull(env)
          && Objects.equals(env.getEnvLevel(), EnvLevel.DEVELOP.getType())) {
        developEnvs.add(env);
      }
    }
    return assembleVOs(developEnvs, userId, admin);
  }

  public EnvironmentVO getEnvironment(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    List<EnvironmentMemberBO> members = isProject(env)
        ? safeMembers(memberRepository.getMembersByEnvId(envId)) : Collections.emptyList();
    DeployEnvironmentBO baseline = isProject(env) ? loadBaseline(env.getBaselineEnvId()) : null;
    Set<String> userIds = new HashSet<>();
    addUserId(userIds, env.getOwnerId());
    addUserId(userIds, env.getCreatorId());
    for (EnvironmentMemberBO member : members) {
      addUserId(userIds, member.getUserId());
    }
    if (Objects.nonNull(baseline)) {
      addUserId(userIds, baseline.getOwnerId());
      addUserId(userIds, baseline.getCreatorId());
    }
    Map<String, UserBO> userMap = accessHelper.getUserMap(userIds);
    return buildVO(env, userMap, members, baseline, userId, admin);
  }

  public Boolean createEnvironment(EnvironmentSaveRequest request) {
    if (Objects.isNull(request)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    Integer category = Objects.isNull(request.getEnvCategory())
        ? EnvCategory.UNIFIED.getType() : request.getEnvCategory();
    if (Objects.equals(category, EnvCategory.UNIFIED.getType())) {
      if (!admin) {
        throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
      }
      return createUnified(request, userId);
    }
    if (Objects.equals(category, EnvCategory.PROJECT.getType())) {
      return createProject(request, userId);
    }
    throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
  }

  public Boolean updateEnvironment(String envId, EnvironmentSaveRequest request) {
    if (Objects.isNull(request)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    if (isProject(env)) {
      return updateProject(env, request, userId, admin);
    }
    return updateUnified(env, request, admin);
  }

  public Boolean deleteEnvironment(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    if (!domainService.canDelete(env, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (!isProject(env)) {
      List<DeployEnvironmentBO> projects = environmentRepository.getProjectsByBaseline(envId);
      if (Objects.nonNull(projects) && !projects.isEmpty()) {
        throw new ApiException(ErrorCode.ENVIRONMENT_REFERENCED);
      }
      if (isReferencedByPipeline(envId)) {
        throw new ApiException(ErrorCode.ENVIRONMENT_REFERENCED);
      }
      cascadeDeleteRows(envId);
      return environmentRepository.deleteEnvironment(envId);
    }
    if (isReferencedByPipeline(envId)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_REFERENCED);
    }
    DeployEnvironmentBO baseline = loadBaseline(env.getBaselineEnvId());
    runQuietly(() -> fallbackService.cleanupProjectView(env, baseline), "cleanup project view");
    runQuietly(() -> provisionService.cleanup(env, baseline), "cleanup project resource");
    releasePortsQuietly(envId);
    cascadeDeleteRows(envId);
    return environmentRepository.deleteEnvironment(envId);
  }

  public EnvironmentCheckResult checkEnvironment(EnvironmentCheckRequest request) {
    accessHelper.requireCurrentUserId();
    return checkService.checkConfig(request);
  }

  public Boolean updateEnvironmentStatus(String envId, EnvironmentStatusRequest request) {
    if (Objects.isNull(request) || Objects.isNull(request.getEnvStatus())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    List<EnvironmentMemberBO> members = safeMembers(memberRepository.getMembersByEnvId(envId));
    if (!domainService.canManage(env, members, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    domainService.validateStatusTransition(env, request.getEnvStatus());
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(envId);
    update.setEnvStatus(request.getEnvStatus());
    return environmentRepository.updateEnvironment(update);
  }

  public Boolean renewEnvironment(String envId, EnvironmentRenewRequest request) {
    if (Objects.isNull(request)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    if (!domainService.canRenew(env, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    String reason = request.getReason() == null ? null : request.getReason().trim();
    if (StringUtils.isBlank(reason)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_RENEW_REASON_REQUIRED);
    }
    if (reason.length() > MAX_REASON_LENGTH) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    Long newExpireAt = EnvironmentTimeSupport.parse(request.getExpireAt());
    long now = System.currentTimeMillis();
    if (Objects.isNull(newExpireAt) || newExpireAt <= now
        || (Objects.nonNull(env.getExpireAt()) && newExpireAt <= env.getExpireAt())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_RENEW_INVALID);
    }
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(envId);
    update.setExpireAt(newExpireAt);
    Boolean updated = environmentRepository.updateEnvironment(update);
    EnvironmentRenewLogBO renewLog = new EnvironmentRenewLogBO();
    renewLog.setEnvId(envId);
    renewLog.setOldExpireAt(env.getExpireAt());
    renewLog.setNewExpireAt(newExpireAt);
    renewLog.setReason(reason);
    renewLog.setOperatorId(userId);
    renewLog.setOperatorName(accessHelper.userDisplayName(userId));
    renewLog.setCreateTime(now);
    renewLogRepository.saveRenewLog(renewLog);
    return updated;
  }

  public Boolean archiveEnvironment(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    List<EnvironmentMemberBO> members = safeMembers(memberRepository.getMembersByEnvId(envId));
    if (!domainService.canManage(env, members, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (!isProject(env)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_STATUS_INVALID);
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    domainService.validateStatusTransition(env, EnvStatus.ARCHIVED.getType());
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(envId);
    update.setEnvStatus(EnvStatus.ARCHIVED.getType());
    Boolean archived = environmentRepository.updateEnvironment(update);
    DeployEnvironmentBO baseline = loadBaseline(env.getBaselineEnvId());
    runQuietly(() -> fallbackService.cleanupProjectView(env, baseline), "cleanup project view");
    runQuietly(() -> provisionService.cleanup(env, baseline), "cleanup project resource");
    releasePortsQuietly(envId);
    return archived;
  }

  public Boolean retryProvision(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    List<EnvironmentMemberBO> members = safeMembers(memberRepository.getMembersByEnvId(envId));
    if (!domainService.canManage(env, members, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (!isProject(env)
        || !Objects.equals(env.getEnvStatus(), EnvStatus.CREATE_FAILED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_STATUS_INVALID);
    }
    DeployEnvironmentBO baseline = requireBaseline(env.getBaselineEnvId());
    applyProjectBaselineConfig(env, baseline);
    DeployEnvironmentBO creating = new DeployEnvironmentBO();
    creating.setEnvId(envId);
    creating.setEnvType(env.getEnvType());
    creating.setAccessParams(env.getAccessParams());
    creating.setRegistryConfigs(env.getRegistryConfigs());
    creating.setEnvStatus(EnvStatus.CREATING.getType());
    environmentRepository.updateEnvironment(creating);
    try {
      EnvironmentProvisionService.ProvisionResult result = provisionService.provision(env, baseline);
      DeployEnvironmentBO update = new DeployEnvironmentBO();
      update.setEnvId(envId);
      update.setLastCheckMsg(EnvironmentTimeSupport.truncate(result.getMessage(), MAX_TEXT_LENGTH));
      if (result.isSuccess()) {
        update.setEnvStatus(EnvStatus.ACTIVE.getType());
        environmentRepository.updateEnvironment(update);
        env.setEnvStatus(EnvStatus.ACTIVE.getType());
        runQuietly(() -> fallbackService.syncProjectEnv(env), "sync project fallback");
      } else {
        update.setEnvStatus(EnvStatus.CREATE_FAILED.getType());
        environmentRepository.updateEnvironment(update);
      }
    } catch (Exception e) {
      DeployEnvironmentBO update = new DeployEnvironmentBO();
      update.setEnvId(envId);
      update.setEnvStatus(EnvStatus.CREATE_FAILED.getType());
      update.setLastCheckMsg(EnvironmentTimeSupport.truncate(
          "创建项目环境失败：" + e.getMessage(), MAX_TEXT_LENGTH));
      environmentRepository.updateEnvironment(update);
    }
    return true;
  }

  public EnvironmentCheckResult checkHealth(String envId) {
    accessHelper.requireCurrentUserId();
    DeployEnvironmentBO env = requireEnv(envId);
    EnvironmentCheckResult result = checkService.checkHealth(env);
    boolean healthy = Boolean.TRUE.equals(result.getHealthy());
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(envId);
    update.setHealthStatus(healthy ? HealthStatus.HEALTHY.getType()
        : HealthStatus.UNHEALTHY.getType());
    update.setLastCheckAt(System.currentTimeMillis());
    update.setLastCheckMsg(EnvironmentTimeSupport.truncate(result.getMessage(), MAX_TEXT_LENGTH));
    environmentRepository.updateEnvironment(update);
    return result;
  }

  public Boolean refreshFallback(String envId) {
    String userId = accessHelper.requireCurrentUserId();
    boolean admin = accessHelper.isAdmin(userId);
    DeployEnvironmentBO env = requireEnv(envId);
    List<EnvironmentMemberBO> members = safeMembers(memberRepository.getMembersByEnvId(envId));
    if (!domainService.canManage(env, members, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    return fallbackService.syncProjectEnv(env);
  }

  public List<EnvironmentAppVO> getEnvironmentApps(String envId) {
    accessHelper.requireCurrentUserId();
    requireEnv(envId);
    List<EnvironmentAppVO> result = new ArrayList<>();
    for (EnvironmentAppBO app : appRepository.getAppsByEnvId(envId)) {
      EnvironmentAppVO vo = new EnvironmentAppVO();
      vo.setServiceId(app.getServiceId());
      vo.setServiceName(StringUtils.isNotBlank(app.getServiceName()) ? app.getServiceName()
          : app.getServiceId());
      vo.setVersion(app.getVersion());
      vo.setDeployTime(EnvironmentTimeSupport.format(app.getDeployTime()));
      vo.setDeployStatus(deployStatusLabel(app.getDeployStatus()));
      vo.setLocalInstanceCount(app.getLocalInstanceCount() == null ? 0
          : app.getLocalInstanceCount());
      vo.setFallbackInstanceCount(app.getFallbackInstanceCount() == null ? 0
          : app.getFallbackInstanceCount());
      vo.setMessage(app.getMessage());
      result.add(vo);
    }
    return result;
  }

  private Boolean createUnified(EnvironmentSaveRequest request, String userId) {
    String envName = validateEnvName(request.getEnvName(), null);
    String envCode = request.getEnvCode() == null ? null : request.getEnvCode().trim();
    domainService.validateUnifiedEnvCode(envCode);
    if (Objects.nonNull(environmentRepository.getEnvByCode(envCode))) {
      throw new ApiException(ErrorCode.ENVIRONMENT_CODE_DUPLICATE);
    }
    Integer envType = request.getEnvType();
    if (!Objects.equals(envType, EnvType.SSH.getType())
        && !Objects.equals(envType, EnvType.K8S.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    EnvAccessParams accessParams = buildUnifiedParams(envType, request.getEnvParams(), null, envCode);
    List<RegistryConfig> registries = EnvironmentParamSupport.normalizeRegistries(
        request.getRegistryList(), null);
    DeployEnvironmentBO env = new DeployEnvironmentBO();
    env.setEnvId(uniqueIdService.getUniqueId());
    env.setEnvName(envName);
    env.setEnvCode(envCode);
    env.setEnvCategory(EnvCategory.UNIFIED.getType());
    env.setEnvLevel(normalizeLevel(request.getEnvLevel()));
    env.setEnvType(envType);
    env.setEnvStatus(EnvStatus.ACTIVE.getType());
    env.setHealthStatus(HealthStatus.UNKNOWN.getType());
    env.setAccessParams(accessParams);
    env.setRegistryConfigs(registries);
    env.setFallbackMode(FallbackMode.NONE.getType());
    env.setEntryUrl(EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getEntryUrl()),
        MAX_TEXT_LENGTH));
    env.setRemark(EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getRemark()),
        MAX_TEXT_LENGTH));
    env.setOwnerId(userId);
    env.setCreatorId(userId);
    return environmentRepository.createEnvironment(env);
  }

  private Boolean createProject(EnvironmentSaveRequest request, String userId) {
    String envName = validateEnvName(request.getEnvName(), null);
    DeployEnvironmentBO baseline = requireBaseline(request.getBaselineEnvId());
    boolean baselineHasRegistry = baseline.getRegistryConfigs() != null
        && !baseline.getRegistryConfigs().isEmpty();
    Integer fallbackMode = request.getFallbackMode() == null
        ? domainService.resolveDefaultFallbackMode(baseline.getEnvType())
        : request.getFallbackMode();
    domainService.validateFallbackMode(baseline.getEnvType(), fallbackMode, baselineHasRegistry);
    long now = System.currentTimeMillis();
    Long expireAt = EnvironmentTimeSupport.parse(request.getExpireAt());
    if (Objects.isNull(expireAt)) {
      expireAt = now + DEFAULT_EXPIRE_DAYS_MILLIS;
    }
    if (expireAt <= now) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String envId = uniqueIdService.getUniqueId();
    String envCode = generateUniqueProjectCode();
    DeployEnvironmentBO env = new DeployEnvironmentBO();
    env.setEnvId(envId);
    env.setEnvName(envName);
    env.setEnvCode(envCode);
    env.setEnvCategory(EnvCategory.PROJECT.getType());
    env.setEnvLevel(baseline.getEnvLevel() == null ? EnvLevel.CUSTOM.getType()
        : baseline.getEnvLevel());
    env.setEnvStatus(EnvStatus.CREATING.getType());
    env.setHealthStatus(HealthStatus.UNKNOWN.getType());
    env.setBaselineEnvId(baseline.getEnvId());
    env.setFallbackMode(fallbackMode);
    env.setExpireAt(expireAt);
    env.setEntryUrl(EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getEntryUrl()),
        MAX_TEXT_LENGTH));
    env.setRemark(EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getRemark()),
        MAX_TEXT_LENGTH));
    env.setOwnerId(userId);
    env.setCreatorId(userId);
    applyProjectBaselineConfig(env, baseline);
    environmentRepository.createEnvironment(env);
    saveMemberRow(envId, userId, EnvMemberRole.OWNER.getRole(), now);
    saveMembers(envId, userId, request.getMembers(), now);
    try {
      EnvironmentProvisionService.ProvisionResult result = provisionService.provision(env, baseline);
      DeployEnvironmentBO update = new DeployEnvironmentBO();
      update.setEnvId(envId);
      update.setLastCheckMsg(EnvironmentTimeSupport.truncate(result.getMessage(), MAX_TEXT_LENGTH));
      if (result.isSuccess()) {
        update.setEnvStatus(EnvStatus.ACTIVE.getType());
        environmentRepository.updateEnvironment(update);
        env.setEnvStatus(EnvStatus.ACTIVE.getType());
        runQuietly(() -> fallbackService.syncProjectEnv(env), "sync project fallback");
      } else {
        update.setEnvStatus(EnvStatus.CREATE_FAILED.getType());
        environmentRepository.updateEnvironment(update);
      }
    } catch (Exception e) {
      DeployEnvironmentBO update = new DeployEnvironmentBO();
      update.setEnvId(envId);
      update.setEnvStatus(EnvStatus.CREATE_FAILED.getType());
      update.setLastCheckMsg(EnvironmentTimeSupport.truncate(
          "创建项目环境失败：" + e.getMessage(), MAX_TEXT_LENGTH));
      environmentRepository.updateEnvironment(update);
    }
    return true;
  }

  private Boolean updateUnified(DeployEnvironmentBO env, EnvironmentSaveRequest request,
      boolean admin) {
    if (!admin) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    String envName = validateEnvName(
        request.getEnvName() == null ? env.getEnvName() : request.getEnvName(), env.getEnvId());
    if (StringUtils.isNotBlank(request.getEnvCode())
        && !Objects.equals(request.getEnvCode().trim(), env.getEnvCode())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_CODE_INVALID);
    }
    Integer envType = request.getEnvType() == null ? env.getEnvType() : request.getEnvType();
    if (!Objects.equals(envType, env.getEnvType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    EnvAccessParams accessParams = buildUnifiedParams(envType, request.getEnvParams(),
        env.getAccessParams(), env.getEnvCode());
    List<RegistryConfig> registries = Objects.isNull(request.getRegistryList())
        ? EnvironmentParamSupport.copyRegistries(env.getRegistryConfigs())
        : EnvironmentParamSupport.normalizeRegistries(request.getRegistryList(),
            env.getRegistryConfigs());
    Integer envLevel = Objects.isNull(request.getEnvLevel()) ? env.getEnvLevel()
        : normalizeLevel(request.getEnvLevel());
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(env.getEnvId());
    update.setEnvName(envName);
    update.setEnvLevel(envLevel);
    update.setEnvType(envType);
    update.setAccessParams(accessParams);
    update.setRegistryConfigs(registries);
    update.setEntryUrl(Objects.isNull(request.getEntryUrl()) ? env.getEntryUrl()
        : EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getEntryUrl()),
            MAX_TEXT_LENGTH));
    update.setRemark(Objects.isNull(request.getRemark()) ? env.getRemark()
        : EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getRemark()),
            MAX_TEXT_LENGTH));
    Boolean updated = environmentRepository.updateEnvironment(update);
    DeployEnvironmentBO merged = new DeployEnvironmentBO();
    merged.setEnvId(env.getEnvId());
    merged.setEnvName(envName);
    merged.setEnvCode(env.getEnvCode());
    merged.setEnvCategory(env.getEnvCategory());
    merged.setEnvType(envType);
    merged.setEnvStatus(env.getEnvStatus());
    merged.setEnvLevel(envLevel);
    merged.setAccessParams(accessParams);
    merged.setRegistryConfigs(registries);
    merged.setEntryUrl(update.getEntryUrl());
    merged.setRemark(update.getRemark());
    merged.setBaselineEnvId(env.getBaselineEnvId());
    merged.setFallbackMode(env.getFallbackMode());
    merged.setOwnerId(env.getOwnerId());
    cascadeBaselineChange(merged);
    return updated;
  }

  private Boolean updateProject(DeployEnvironmentBO env, EnvironmentSaveRequest request,
      String userId, boolean admin) {
    List<EnvironmentMemberBO> members = safeMembers(
        memberRepository.getMembersByEnvId(env.getEnvId()));
    if (!domainService.canManage(env, members, userId, admin)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
    }
    if (Objects.equals(env.getEnvStatus(), EnvStatus.ARCHIVED.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
    }
    String envName = validateEnvName(
        request.getEnvName() == null ? env.getEnvName() : request.getEnvName(), env.getEnvId());
    DeployEnvironmentBO baseline = loadBaseline(env.getBaselineEnvId());
    if (Objects.isNull(baseline)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_BASELINE_INVALID);
    }
    boolean baselineHasRegistry = baseline.getRegistryConfigs() != null
        && !baseline.getRegistryConfigs().isEmpty();
    Integer oldMode = Objects.isNull(env.getFallbackMode()) ? FallbackMode.NONE.getType()
        : env.getFallbackMode();
    Integer fallbackMode = Objects.isNull(request.getFallbackMode()) ? oldMode
        : request.getFallbackMode();
    domainService.validateFallbackMode(baseline.getEnvType(), fallbackMode, baselineHasRegistry);
    String oldOwnerId = StringUtils.defaultIfBlank(env.getOwnerId(), userId);
    String ownerId = StringUtils.isBlank(request.getOwnerId()) ? oldOwnerId
        : request.getOwnerId().trim();
    boolean ownerChanged = !Objects.equals(ownerId, oldOwnerId);
    if (ownerChanged) {
      if (!admin && !Objects.equals(userId, oldOwnerId)) {
        throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
      }
      Set<String> candidates = new HashSet<>();
      addUserId(candidates, oldOwnerId);
      addUserId(candidates, userId);
      for (EnvironmentMemberBO member : members) {
        if (Objects.nonNull(member)) {
          addUserId(candidates, member.getUserId());
        }
      }
      if (Objects.nonNull(request.getMembers())) {
        for (EnvironmentMemberRequest member : request.getMembers()) {
          if (Objects.nonNull(member)) {
            addUserId(candidates, member.getUserId());
          }
        }
      }
      if (!candidates.contains(ownerId)) {
        throw new ApiException(ErrorCode.ENVIRONMENT_NO_PERMISSION);
      }
    }
    if (!Objects.equals(oldMode, fallbackMode)) {
      runQuietly(() -> fallbackService.cleanupProjectView(env, baseline, oldMode),
          "cleanup project view");
    }
    DeployEnvironmentBO update = new DeployEnvironmentBO();
    update.setEnvId(env.getEnvId());
    update.setEnvName(envName);
    update.setFallbackMode(fallbackMode);
    update.setOwnerId(ownerId);
    update.setEntryUrl(Objects.isNull(request.getEntryUrl()) ? env.getEntryUrl()
        : EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getEntryUrl()),
            MAX_TEXT_LENGTH));
    update.setRemark(Objects.isNull(request.getRemark()) ? env.getRemark()
        : EnvironmentTimeSupport.truncate(StringUtils.trimToNull(request.getRemark()),
            MAX_TEXT_LENGTH));
    Boolean updated = environmentRepository.updateEnvironment(update);
    if (Objects.nonNull(request.getMembers()) || ownerChanged) {
      reconcileMembers(env.getEnvId(), ownerId, request.getMembers());
    }
    env.setEnvName(envName);
    env.setFallbackMode(fallbackMode);
    env.setOwnerId(ownerId);
    env.setEntryUrl(update.getEntryUrl());
    env.setRemark(update.getRemark());
    runQuietly(() -> fallbackService.syncProjectEnv(env), "sync project fallback");
    return updated;
  }

  /**
   * 基线环境配置变更后，级联刷新所有关联项目环境的接入参数、注册中心与兜底视图
   */
  private void cascadeBaselineChange(DeployEnvironmentBO baseline) {
    List<DeployEnvironmentBO> projects = environmentRepository.getProjectsByBaseline(
        baseline.getEnvId());
    if (Objects.isNull(projects) || projects.isEmpty()) {
      return;
    }
    boolean baselineHasRegistry = baseline.getRegistryConfigs() != null
        && !baseline.getRegistryConfigs().isEmpty();
    for (DeployEnvironmentBO project : projects) {
      try {
        boolean modeDowngrade = Objects.equals(project.getFallbackMode(),
            FallbackMode.REGISTRY_NAMESPACE.getType()) && !baselineHasRegistry;
        if (modeDowngrade) {
          runQuietly(() -> fallbackService.cleanupProjectView(project, baseline,
              FallbackMode.REGISTRY_NAMESPACE.getType()), "cleanup project view");
        }
        DeployEnvironmentBO update = new DeployEnvironmentBO();
        update.setEnvId(project.getEnvId());
        update.setEnvType(baseline.getEnvType());
        update.setAccessParams(deriveProjectAccessParams(baseline, project.getEnvCode()));
        update.setRegistryConfigs(
            EnvironmentParamSupport.copyRegistries(baseline.getRegistryConfigs()));
        if (modeDowngrade) {
          update.setFallbackMode(FallbackMode.NONE.getType());
        }
        environmentRepository.updateEnvironment(update);
        project.setEnvType(update.getEnvType());
        project.setAccessParams(update.getAccessParams());
        project.setRegistryConfigs(update.getRegistryConfigs());
        if (modeDowngrade) {
          project.setFallbackMode(FallbackMode.NONE.getType());
        }
        runQuietly(() -> fallbackService.syncProjectEnv(project), "sync project fallback");
      } catch (Exception e) {
        log.warn("cascade baseline change failed baseline={} project={} message={}",
            baseline.getEnvId(), project.getEnvId(), e.getMessage());
      }
    }
  }

  private List<EnvironmentVO> assembleVOs(List<DeployEnvironmentBO> envs, String currentUserId,
      boolean admin) {
    if (Objects.isNull(envs) || envs.isEmpty()) {
      return new ArrayList<>();
    }
    Map<String, List<EnvironmentMemberBO>> memberMap = new HashMap<>();
    Map<String, DeployEnvironmentBO> baselineMap = new HashMap<>();
    Set<String> userIds = new HashSet<>();
    Set<String> baselineIds = new HashSet<>();
    for (DeployEnvironmentBO env : envs) {
      if (Objects.isNull(env)) {
        continue;
      }
      if (isProject(env)) {
        memberMap.put(env.getEnvId(),
            safeMembers(memberRepository.getMembersByEnvId(env.getEnvId())));
        addUserId(baselineIds, env.getBaselineEnvId());
      }
      addUserId(userIds, env.getOwnerId());
      addUserId(userIds, env.getCreatorId());
    }
    for (String baselineId : baselineIds) {
      DeployEnvironmentBO baseline = environmentRepository.getEnvironment(baselineId);
      if (Objects.nonNull(baseline)) {
        baselineMap.put(baselineId, baseline);
        addUserId(userIds, baseline.getOwnerId());
        addUserId(userIds, baseline.getCreatorId());
      }
    }
    for (List<EnvironmentMemberBO> members : memberMap.values()) {
      for (EnvironmentMemberBO member : members) {
        if (Objects.nonNull(member)) {
          addUserId(userIds, member.getUserId());
        }
      }
    }
    Map<String, UserBO> userMap = accessHelper.getUserMap(userIds);
    List<EnvironmentVO> result = new ArrayList<>();
    for (DeployEnvironmentBO env : envs) {
      if (Objects.isNull(env)) {
        continue;
      }
      List<EnvironmentMemberBO> members = memberMap.get(env.getEnvId());
      DeployEnvironmentBO baseline = baselineMap.get(env.getBaselineEnvId());
      result.add(buildVO(env, userMap, members == null ? Collections.emptyList() : members,
          baseline, currentUserId, admin));
    }
    return result;
  }

  private EnvironmentVO buildVO(DeployEnvironmentBO env, Map<String, UserBO> userMap,
      List<EnvironmentMemberBO> members, DeployEnvironmentBO baseline, String currentUserId,
      boolean admin) {
    EnvironmentVO vo = new EnvironmentVO();
    vo.setEnvId(env.getEnvId());
    vo.setEnvName(env.getEnvName());
    vo.setEnvCode(env.getEnvCode());
    vo.setEnvCategory(env.getEnvCategory());
    vo.setEnvLevel(Objects.isNull(env.getEnvLevel()) ? EnvLevel.CUSTOM.getType()
        : env.getEnvLevel());
    vo.setEnvType(env.getEnvType());
    vo.setEnvStatus(env.getEnvStatus());
    vo.setHealthStatus(Objects.isNull(env.getHealthStatus()) ? HealthStatus.UNKNOWN.getType()
        : env.getHealthStatus());
    vo.setLastCheckAt(EnvironmentTimeSupport.format(env.getLastCheckAt()));
    vo.setLastCheckMsg(env.getLastCheckMsg());
    if (isProject(env)) {
      vo.setEnvParams(EnvironmentParamSupport.toMaskedMap(resolveProjectParams(env, baseline)));
      vo.setRegistryList(EnvironmentParamSupport.maskRegistries(
          Objects.nonNull(baseline) ? baseline.getRegistryConfigs() : env.getRegistryConfigs()));
      vo.setBaselineEnvId(env.getBaselineEnvId());
      if (Objects.nonNull(baseline)) {
        vo.setBaselineEnvName(baseline.getEnvName());
        vo.setBaselineEnvCode(baseline.getEnvCode());
        vo.setBaselineEnvType(baseline.getEnvType());
      }
    } else {
      vo.setEnvParams(EnvironmentParamSupport.toMaskedMap(env.getAccessParams()));
      vo.setRegistryList(EnvironmentParamSupport.maskRegistries(env.getRegistryConfigs()));
    }
    vo.setFallbackMode(Objects.isNull(env.getFallbackMode()) ? FallbackMode.NONE.getType()
        : env.getFallbackMode());
    vo.setExpireAt(EnvironmentTimeSupport.format(env.getExpireAt()));
    vo.setEntryUrl(env.getEntryUrl());
    vo.setRemark(env.getRemark());
    vo.setOwnerId(env.getOwnerId());
    vo.setOwnerName(accessHelper.displayName(userMap, env.getOwnerId()));
    vo.setCreatorId(env.getCreatorId());
    vo.setCreatorName(accessHelper.displayName(userMap, env.getCreatorId()));
    List<EnvironmentMemberBO> safeMemberList = Objects.isNull(members)
        ? Collections.emptyList() : members;
    List<EnvironmentMemberVO> memberVOs = new ArrayList<>();
    if (isProject(env)) {
      Map<String, EnvironmentMemberVO> ordered = new LinkedHashMap<>();
      if (StringUtils.isNotBlank(env.getOwnerId())) {
        ordered.put(env.getOwnerId(),
            toMemberVO(env.getOwnerId(), EnvMemberRole.OWNER.getRole(), userMap));
      }
      for (EnvironmentMemberBO member : safeMemberList) {
        if (Objects.isNull(member) || StringUtils.isBlank(member.getUserId())
            || Objects.equals(member.getUserId(), env.getOwnerId())) {
          continue;
        }
        ordered.putIfAbsent(member.getUserId(), toMemberVO(member.getUserId(),
            StringUtils.isBlank(member.getRole()) ? EnvMemberRole.MEMBER.getRole()
                : member.getRole(), userMap));
      }
      memberVOs.addAll(ordered.values());
      vo.setMembers(memberVOs);
      vo.setMemberCount(memberVOs.size());
    } else {
      vo.setMembers(memberVOs);
      vo.setMemberCount(0);
    }
    vo.setCanManage(domainService.canManage(env, safeMemberList, currentUserId, admin));
    vo.setCanRenew(domainService.canRenew(env, currentUserId, admin));
    vo.setCreateTime(EnvironmentTimeSupport.format(env.getCreateTime()));
    vo.setUpdateTime(EnvironmentTimeSupport.format(env.getUpdateTime()));
    return vo;
  }

  private EnvironmentMemberVO toMemberVO(String userId, String role, Map<String, UserBO> userMap) {
    EnvironmentMemberVO vo = new EnvironmentMemberVO();
    vo.setUserId(userId);
    vo.setRole(role);
    UserBO user = userMap.get(userId);
    if (Objects.nonNull(user)) {
      vo.setUserName(user.getUserName());
      vo.setNickName(user.getNickName());
    }
    return vo;
  }

  private EnvAccessParams resolveProjectParams(DeployEnvironmentBO env,
      DeployEnvironmentBO baseline) {
    if (Objects.nonNull(env.getAccessParams())) {
      return env.getAccessParams();
    }
    if (Objects.nonNull(baseline)) {
      return deriveProjectAccessParams(baseline, env.getEnvCode());
    }
    return null;
  }

  private void applyProjectBaselineConfig(DeployEnvironmentBO project,
      DeployEnvironmentBO baseline) {
    project.setEnvType(baseline.getEnvType());
    project.setAccessParams(deriveProjectAccessParams(baseline, project.getEnvCode()));
    project.setRegistryConfigs(
        EnvironmentParamSupport.copyRegistries(baseline.getRegistryConfigs()));
  }

  private EnvAccessParams deriveProjectAccessParams(DeployEnvironmentBO baseline, String envCode) {
    EnvAccessParams baseParams = baseline.getAccessParams();
    if (Objects.equals(baseline.getEnvType(), EnvType.K8S.getType())
        && baseParams instanceof K8SAccessParams) {
      K8SAccessParams copy = copyK8S((K8SAccessParams) baseParams);
      copy.setNamespace(envCode);
      return copy;
    }
    if (Objects.equals(baseline.getEnvType(), EnvType.SSH.getType())
        && baseParams instanceof SSHParams) {
      SSHParams copy = copySSH((SSHParams) baseParams);
      copy.setRemotePath(
          EnvironmentParamSupport.projectRemotePath(copy.getRemotePath(), envCode));
      return copy;
    }
    return baseParams;
  }

  private K8SAccessParams copyK8S(K8SAccessParams source) {
    K8SAccessParams copy = new K8SAccessParams();
    copy.setApiService(source.getApiService());
    copy.setToken(source.getToken());
    copy.setRepository(source.getRepository());
    copy.setNamespace(source.getNamespace());
    copy.setSecretName(source.getSecretName());
    return copy;
  }

  private SSHParams copySSH(SSHParams source) {
    SSHParams copy = new SSHParams();
    copy.setRemotePath(source.getRemotePath());
    copy.setSshIp(source.getSshIp());
    copy.setSshPort(source.getSshPort());
    copy.setUser(source.getUser());
    copy.setPassword(source.getPassword());
    copy.setPortRange(source.getPortRange());
    return copy;
  }

  private EnvAccessParams buildUnifiedParams(Integer envType, Map<String, Object> paramMap,
      EnvAccessParams existing, String envCode) {
    if (Objects.equals(envType, EnvType.K8S.getType())) {
      K8SAccessParams params = EnvironmentParamSupport.toK8SParams(paramMap,
          existing instanceof K8SAccessParams ? (K8SAccessParams) existing : null);
      if (StringUtils.isBlank(params.getApiService()) || StringUtils.isBlank(params.getToken())) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
      params.setNamespace(envCode);
      return params;
    }
    if (Objects.equals(envType, EnvType.SSH.getType())) {
      SSHParams params = EnvironmentParamSupport.toSSHParams(paramMap,
          existing instanceof SSHParams ? (SSHParams) existing : null);
      if (StringUtils.isBlank(params.getSshIp()) || StringUtils.isBlank(params.getUser())
          || StringUtils.isBlank(params.getPassword())) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
      if (Objects.isNull(params.getSshPort()) || params.getSshPort() < 1
          || params.getSshPort() > 65535) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
      }
      params.setRemotePath(EnvironmentParamSupport.normalizeBasePath(params.getRemotePath()));
      if (StringUtils.isNotBlank(params.getPortRange())) {
        domainService.parsePortRange(params.getPortRange());
      } else {
        params.setPortRange(null);
      }
      return params;
    }
    throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
  }

  private String validateEnvName(String envName, String excludeEnvId) {
    if (StringUtils.isBlank(envName)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    String trimmed = envName.trim();
    if (trimmed.length() > MAX_NAME_LENGTH) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
    }
    DeployEnvironmentBO duplicate = environmentRepository.getUnArchivedEnvByName(trimmed);
    if (Objects.nonNull(duplicate) && !Objects.equals(duplicate.getEnvId(), excludeEnvId)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_NAME_DUPLICATE);
    }
    return trimmed;
  }

  private Integer normalizeLevel(Integer level) {
    if (Objects.isNull(level)) {
      return EnvLevel.CUSTOM.getType();
    }
    if (Objects.equals(level, EnvLevel.DEVELOP.getType())
        || Objects.equals(level, EnvLevel.TEST.getType())
        || Objects.equals(level, EnvLevel.STAGING.getType())
        || Objects.equals(level, EnvLevel.PROD.getType())
        || Objects.equals(level, EnvLevel.CUSTOM.getType())) {
      return level;
    }
    throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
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

  private DeployEnvironmentBO loadBaseline(String baselineEnvId) {
    if (StringUtils.isBlank(baselineEnvId)) {
      return null;
    }
    return environmentRepository.getEnvironment(baselineEnvId);
  }

  private DeployEnvironmentBO requireBaseline(String baselineEnvId) {
    DeployEnvironmentBO baseline = loadBaseline(baselineEnvId);
    if (Objects.isNull(baseline)
        || !Objects.equals(baseline.getEnvCategory(), EnvCategory.UNIFIED.getType())
        || !Objects.equals(baseline.getEnvStatus(), EnvStatus.ACTIVE.getType())
        || !Objects.equals(baseline.getEnvLevel(), EnvLevel.DEVELOP.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_BASELINE_INVALID);
    }
    return baseline;
  }

  private boolean isProject(DeployEnvironmentBO env) {
    return Objects.nonNull(env)
        && Objects.equals(env.getEnvCategory(), EnvCategory.PROJECT.getType());
  }

  private String generateUniqueProjectCode() {
    for (int i = 0; i < 10; i++) {
      String code = domainService.generateProjectEnvCode();
      if (Objects.isNull(environmentRepository.getEnvByCode(code))) {
        return code;
      }
    }
    throw new ApiException(ErrorCode.ENVIRONMENT_PARAM_INVALID);
  }

  private void saveMembers(String envId, String ownerId, List<EnvironmentMemberRequest> members,
      long now) {
    if (Objects.isNull(members)) {
      return;
    }
    Set<String> saved = new HashSet<>();
    for (EnvironmentMemberRequest item : members) {
      if (Objects.isNull(item) || StringUtils.isBlank(item.getUserId())) {
        continue;
      }
      String memberId = item.getUserId().trim();
      if (Objects.equals(memberId, ownerId) || !saved.add(memberId)) {
        continue;
      }
      saveMemberRow(envId, memberId, EnvMemberRole.MEMBER.getRole(), now);
    }
  }

  private void saveMemberRow(String envId, String userId, String role, long now) {
    EnvironmentMemberBO member = new EnvironmentMemberBO();
    member.setEnvId(envId);
    member.setUserId(userId);
    member.setRole(role);
    member.setCreateTime(now);
    memberRepository.saveMember(member);
  }

  /**
   * 对齐成员列表：requested 为 null 时仅调整 owner 行角色
   */
  private void reconcileMembers(String envId, String ownerId,
      List<EnvironmentMemberRequest> requested) {
    List<EnvironmentMemberBO> existing = safeMembers(memberRepository.getMembersByEnvId(envId));
    Map<String, EnvironmentMemberBO> existingMap = new LinkedHashMap<>();
    for (EnvironmentMemberBO member : existing) {
      if (Objects.nonNull(member) && StringUtils.isNotBlank(member.getUserId())) {
        existingMap.putIfAbsent(member.getUserId(), member);
      }
    }
    if (Objects.isNull(requested)) {
      for (EnvironmentMemberBO member : existing) {
        if (Objects.isNull(member) || StringUtils.isBlank(member.getUserId())) {
          continue;
        }
        boolean isOwner = Objects.equals(member.getUserId(), ownerId);
        String targetRole = isOwner ? EnvMemberRole.OWNER.getRole()
            : EnvMemberRole.MEMBER.getRole();
        if (!Objects.equals(targetRole, member.getRole())) {
          memberRepository.updateMemberRole(envId, member.getUserId(), targetRole);
        }
      }
      if (!existingMap.containsKey(ownerId)) {
        saveMemberRow(envId, ownerId, EnvMemberRole.OWNER.getRole(), System.currentTimeMillis());
      }
      return;
    }
    Set<String> desired = new LinkedHashSet<>();
    for (EnvironmentMemberRequest item : requested) {
      if (Objects.isNull(item) || StringUtils.isBlank(item.getUserId())) {
        continue;
      }
      String memberId = item.getUserId().trim();
      if (!Objects.equals(memberId, ownerId)) {
        desired.add(memberId);
      }
    }
    for (EnvironmentMemberBO member : existing) {
      if (Objects.isNull(member) || StringUtils.isBlank(member.getUserId())) {
        continue;
      }
      String existingId = member.getUserId();
      if (Objects.equals(existingId, ownerId)) {
        continue;
      }
      if (!desired.contains(existingId)) {
        memberRepository.deleteMember(envId, existingId);
      } else {
        if (!EnvMemberRole.MEMBER.getRole().equals(member.getRole())) {
          memberRepository.updateMemberRole(envId, existingId, EnvMemberRole.MEMBER.getRole());
        }
        desired.remove(existingId);
      }
    }
    long now = System.currentTimeMillis();
    for (String memberId : desired) {
      saveMemberRow(envId, memberId, EnvMemberRole.MEMBER.getRole(), now);
    }
    EnvironmentMemberBO ownerRow = existingMap.get(ownerId);
    if (Objects.isNull(ownerRow)) {
      saveMemberRow(envId, ownerId, EnvMemberRole.OWNER.getRole(), now);
    } else if (!EnvMemberRole.OWNER.getRole().equals(ownerRow.getRole())) {
      memberRepository.updateMemberRole(envId, ownerId, EnvMemberRole.OWNER.getRole());
    }
  }

  private boolean isReferencedByPipeline(String envId) {
    List<PipelineNodeBO> nodes = pipelineNodeRepository.getAllNodes();
    if (Objects.isNull(nodes)) {
      return false;
    }
    for (PipelineNodeBO node : nodes) {
      if (Objects.isNull(node) || Objects.isNull(node.getConfigDetail())
          || Objects.isNull(node.getConfigDetail().getParamList())) {
        continue;
      }
      Object value = node.getConfigDetail().getParamList().get(DEPLOY_ENV_PARAM_KEY);
      if (Objects.nonNull(value) && Objects.equals(String.valueOf(value).trim(), envId)) {
        return true;
      }
    }
    return false;
  }

  private void cascadeDeleteRows(String envId) {
    memberRepository.deleteMembersByEnvId(envId);
    variableRepository.deleteVariablesByEnvId(envId);
    appRepository.deleteAppsByEnvId(envId);
    recordRepository.deleteRecordsByEnvId(envId);
    renewLogRepository.deleteRenewLogsByEnvId(envId);
  }

  private void releasePortsQuietly(String envId) {
    try {
      masterCommand.releaseEnvironmentPorts(envId);
    } catch (Exception e) {
      log.warn("release environment ports failed env={} message={}", envId, e.getMessage());
    }
  }

  private void runQuietly(Runnable action, String scene) {
    try {
      action.run();
    } catch (Exception e) {
      log.warn("{} failed message={}", scene, e.getMessage());
    }
  }

  private void addUserId(Set<String> userIds, String userId) {
    if (StringUtils.isNotBlank(userId)) {
      userIds.add(userId.trim());
    }
  }

  private List<EnvironmentMemberBO> safeMembers(List<EnvironmentMemberBO> members) {
    return Objects.isNull(members) ? Collections.emptyList() : members;
  }

  private String deployStatusLabel(Integer deployStatus) {
    if (Objects.equals(deployStatus, 1)) {
      return "部署中";
    }
    if (Objects.equals(deployStatus, 2)) {
      return "部署成功";
    }
    if (Objects.equals(deployStatus, 3)) {
      return "部署失败";
    }
    return null;
  }
}
