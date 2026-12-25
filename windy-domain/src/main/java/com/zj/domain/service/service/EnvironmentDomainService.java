package com.zj.domain.service.service;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.FallbackMode;
import java.security.SecureRandom;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * 环境管理领域规则：编码/变量名/端口段/兜底模式校验、状态流转与权限判定。
 *
 * <p>纯业务规则，不依赖持久化框架，由 DomainServiceConfiguration 注册。</p>
 */
public class EnvironmentDomainService {

  private static final Pattern ENV_CODE_PATTERN = Pattern.compile("^[a-z][a-z0-9-]{1,31}$");
  private static final Pattern PROJECT_CODE_PATTERN = Pattern.compile("^proj-[a-z0-9]{8}$");
  private static final Pattern VARIABLE_KEY_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]*$");
  private static final String VARIABLE_KEY_RESERVED_PREFIX = "WINDY_";
  private static final String PROJECT_CODE_CHARS = "abcdefghijklmnopqrstuvwxyz0123456789";
  private static final SecureRandom RANDOM = new SecureRandom();

  /**
   * 校验统一环境编码：小写字母开头，仅含小写字母、数字、中划线，长度 2-32
   */
  public void validateUnifiedEnvCode(String envCode) {
    if (envCode == null || !ENV_CODE_PATTERN.matcher(envCode).matches()) {
      throw new ApiException(ErrorCode.ENVIRONMENT_CODE_INVALID);
    }
  }

  /**
   * 生成项目环境编码：proj- 前缀 + 8 位小写字母数字
   */
  public String generateProjectEnvCode() {
    StringBuilder builder = new StringBuilder("proj-");
    for (int i = 0; i < 8; i++) {
      builder.append(PROJECT_CODE_CHARS.charAt(RANDOM.nextInt(PROJECT_CODE_CHARS.length())));
    }
    return builder.toString();
  }

  /**
   * 判断是否为合法的项目环境编码格式
   */
  public boolean isProjectEnvCode(String envCode) {
    return envCode != null && PROJECT_CODE_PATTERN.matcher(envCode).matches();
  }

  /**
   * 校验环境变量名：大写字母开头，仅含大写字母、数字、下划线，禁止 WINDY_ 前缀
   */
  public void validateVariableKey(String varKey) {
    if (varKey == null || !VARIABLE_KEY_PATTERN.matcher(varKey).matches()
        || varKey.startsWith(VARIABLE_KEY_RESERVED_PREFIX)) {
      throw new ApiException(ErrorCode.ENVIRONMENT_VARIABLE_KEY_INVALID);
    }
  }

  /**
   * 校验统一环境端口段，格式 start-end；返回 null 表示未配置
   */
  public int[] parsePortRange(String portRange) {
    if (portRange == null || portRange.trim().isEmpty()) {
      return null;
    }
    String[] parts = portRange.trim().split("-");
    if (parts.length != 2) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PORT_RANGE_INVALID);
    }
    try {
      int start = Integer.parseInt(parts[0].trim());
      int end = Integer.parseInt(parts[1].trim());
      if (start < 1 || end > 65535 || start > end) {
        throw new ApiException(ErrorCode.ENVIRONMENT_PORT_RANGE_INVALID);
      }
      return new int[]{start, end};
    } catch (NumberFormatException e) {
      throw new ApiException(ErrorCode.ENVIRONMENT_PORT_RANGE_INVALID);
    }
  }

  /**
   * 项目环境默认兜底模式：K8S 默认 K8S_SERVICE，SSH 默认未启用
   */
  public Integer resolveDefaultFallbackMode(Integer envType) {
    if (Objects.equals(envType, EnvType.K8S.getType())) {
      return FallbackMode.K8S_SERVICE.getType();
    }
    return FallbackMode.NONE.getType();
  }

  /**
   * 校验项目环境兜底模式：K8S_SERVICE 仅 K8S 环境可用；REGISTRY_NAMESPACE 需要基线配置了注册中心
   */
  public void validateFallbackMode(Integer envType, Integer fallbackMode,
      boolean baselineHasRegistry) {
    Integer mode = fallbackMode == null ? FallbackMode.NONE.getType() : fallbackMode;
    if (Objects.equals(mode, FallbackMode.K8S_SERVICE.getType())) {
      if (!Objects.equals(envType, EnvType.K8S.getType())) {
        throw new ApiException(ErrorCode.ENVIRONMENT_FALLBACK_INVALID);
      }
      return;
    }
    if (Objects.equals(mode, FallbackMode.REGISTRY_NAMESPACE.getType())) {
      if (!baselineHasRegistry) {
        throw new ApiException(ErrorCode.ENVIRONMENT_FALLBACK_INVALID);
      }
      return;
    }
    if (!Objects.equals(mode, FallbackMode.NONE.getType())) {
      throw new ApiException(ErrorCode.ENVIRONMENT_FALLBACK_INVALID);
    }
  }

  /**
   * 校验环境状态流转是否合法
   */
  public void validateStatusTransition(DeployEnvironmentBO environment, Integer targetStatus) {
    Integer current = environment.getEnvStatus();
    if (Objects.equals(current, targetStatus)) {
      return;
    }
    boolean project = Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType());
    if (project) {
      if (Objects.equals(current, EnvStatus.ARCHIVED.getType())) {
        throw new ApiException(ErrorCode.ENVIRONMENT_ARCHIVED);
      }
      boolean valid = Objects.equals(EnvStatus.CREATING.getType(), current)
              && (Objects.equals(EnvStatus.ACTIVE.getType(), targetStatus)
                  || Objects.equals(EnvStatus.CREATE_FAILED.getType(), targetStatus))
          || Objects.equals(EnvStatus.CREATE_FAILED.getType(), current)
              && (Objects.equals(EnvStatus.CREATING.getType(), targetStatus)
                  || Objects.equals(EnvStatus.ARCHIVED.getType(), targetStatus))
          || Objects.equals(EnvStatus.ACTIVE.getType(), current)
              && (Objects.equals(EnvStatus.DISABLED.getType(), targetStatus)
                  || Objects.equals(EnvStatus.ARCHIVED.getType(), targetStatus))
          || Objects.equals(EnvStatus.DISABLED.getType(), current)
              && (Objects.equals(EnvStatus.ACTIVE.getType(), targetStatus)
                  || Objects.equals(EnvStatus.ARCHIVED.getType(), targetStatus));
      if (!valid) {
        throw new ApiException(ErrorCode.ENVIRONMENT_STATUS_INVALID);
      }
      return;
    }
    boolean valid = Objects.equals(EnvStatus.ACTIVE.getType(), current)
            && Objects.equals(EnvStatus.DISABLED.getType(), targetStatus)
        || Objects.equals(EnvStatus.DISABLED.getType(), current)
            && Objects.equals(EnvStatus.ACTIVE.getType(), targetStatus);
    if (!valid) {
      throw new ApiException(ErrorCode.ENVIRONMENT_STATUS_INVALID);
    }
  }

  /**
   * 判断用户是否可以管理环境：平台管理员可管理全部；统一环境仅管理员；项目环境 owner/member 可管理
   */
  public boolean canManage(DeployEnvironmentBO environment, List<EnvironmentMemberBO> members,
      String userId, boolean admin) {
    if (admin) {
      return true;
    }
    if (!Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType())) {
      return false;
    }
    if (Objects.equals(environment.getOwnerId(), userId)) {
      return true;
    }
    return members != null && members.stream()
        .anyMatch(member -> Objects.equals(member.getUserId(), userId));
  }

  /**
   * 判断用户是否可以续期：仅项目环境负责人（平台管理员兜底）
   */
  public boolean canRenew(DeployEnvironmentBO environment, String userId, boolean admin) {
    if (!Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType())) {
      return false;
    }
    return admin || Objects.equals(environment.getOwnerId(), userId);
  }

  /**
   * 判断用户是否可以物理删除环境：平台管理员或项目环境负责人
   */
  public boolean canDelete(DeployEnvironmentBO environment, String userId, boolean admin) {
    if (admin) {
      return true;
    }
    return Objects.equals(environment.getEnvCategory(), EnvCategory.PROJECT.getType())
        && Objects.equals(environment.getOwnerId(), userId);
  }
}
