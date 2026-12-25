package com.zj.domain.service.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.service.DeployEnvironmentBO;
import com.zj.domain.entity.bo.service.EnvironmentMemberBO;
import com.zj.domain.entity.enums.EnvCategory;
import com.zj.domain.entity.enums.EnvStatus;
import com.zj.domain.entity.enums.EnvType;
import com.zj.domain.entity.enums.FallbackMode;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 环境管理领域规则测试：编码/变量名/端口段校验、兜底模式、状态流转与权限判定。
 *
 * @author guyuelan
 */
public class EnvironmentDomainServiceTest {

  private final EnvironmentDomainService service = new EnvironmentDomainService();

  @Test
  void validateUnifiedEnvCodeShouldEnforcePattern() {
    service.validateUnifiedEnvCode("dev");
    service.validateUnifiedEnvCode("dev-1");
    service.validateUnifiedEnvCode("a1-b2");
    service.validateUnifiedEnvCode("a" + repeat('b', 31));

    assertCodeInvalid(null);
    assertCodeInvalid("");
    assertCodeInvalid("a");
    assertCodeInvalid("A1");
    assertCodeInvalid("1abc");
    assertCodeInvalid("dev_env");
    assertCodeInvalid("dev env");
    assertCodeInvalid("a" + repeat('b', 32));
  }

  @Test
  void projectEnvCodeShouldBeGeneratedAndRecognized() {
    String code = service.generateProjectEnvCode();

    assertTrue(code.matches("^proj-[a-z0-9]{8}$"), code);
    assertTrue(service.isProjectEnvCode(code));
    assertTrue(service.isProjectEnvCode("proj-abc12345"));
    assertFalse(service.isProjectEnvCode(null));
    assertFalse(service.isProjectEnvCode("proj-ABC12345"));
    assertFalse(service.isProjectEnvCode("proj-abc1234"));
    assertFalse(service.isProjectEnvCode("dev-abc12345"));
  }

  @Test
  void validateVariableKeyShouldRejectInvalidAndReservedKeys() {
    service.validateVariableKey("KEY");
    service.validateVariableKey("A1_B2");
    service.validateVariableKey("A_B");

    assertVariableKeyInvalid(null);
    assertVariableKeyInvalid("");
    assertVariableKeyInvalid("key");
    assertVariableKeyInvalid("1KEY");
    assertVariableKeyInvalid("KEY-1");
    assertVariableKeyInvalid("WINDY_KEY");
    assertVariableKeyInvalid("WINDY_");
  }

  @Test
  void validateVariableKeyShouldAllowAKeyThatStartsWithReservedPrefixLettersOnly() {
    service.validateVariableKey("WINDYKEY");
  }

  @Test
  void parsePortRangeShouldParseAndValidateRange() {
    assertNull(service.parsePortRange(null));
    assertNull(service.parsePortRange("   "));
    assertArrayEquals(new int[]{8080, 8090}, service.parsePortRange("8080-8090"));
    assertArrayEquals(new int[]{8080, 8090}, service.parsePortRange(" 8080 - 8090 "));
    assertArrayEquals(new int[]{8080, 8080}, service.parsePortRange("8080-8080"));
    assertArrayEquals(new int[]{1, 65535}, service.parsePortRange("1-65535"));

    assertPortRangeInvalid("8080");
    assertPortRangeInvalid("8080-8090-9000");
    assertPortRangeInvalid("0-80");
    assertPortRangeInvalid("80-70000");
    assertPortRangeInvalid("9000-8000");
    assertPortRangeInvalid("a-b");
  }

  @Test
  void resolveDefaultFallbackModeShouldDependOnEnvType() {
    assertEquals(FallbackMode.K8S_SERVICE.getType(),
        service.resolveDefaultFallbackMode(EnvType.K8S.getType()));
    assertEquals(FallbackMode.NONE.getType(),
        service.resolveDefaultFallbackMode(EnvType.SSH.getType()));
    assertEquals(FallbackMode.NONE.getType(), service.resolveDefaultFallbackMode(null));
  }

  @Test
  void validateFallbackModeShouldCheckEnvTypeAndRegistryBaseline() {
    service.validateFallbackMode(EnvType.K8S.getType(), null, false);
    service.validateFallbackMode(EnvType.SSH.getType(), FallbackMode.NONE.getType(), false);
    service.validateFallbackMode(EnvType.K8S.getType(), FallbackMode.K8S_SERVICE.getType(), false);
    service.validateFallbackMode(EnvType.SSH.getType(), FallbackMode.REGISTRY_NAMESPACE.getType(),
        true);

    assertFallbackInvalid(EnvType.SSH.getType(), FallbackMode.K8S_SERVICE.getType(), true);
    assertFallbackInvalid(EnvType.K8S.getType(), FallbackMode.REGISTRY_NAMESPACE.getType(), false);
    assertFallbackInvalid(EnvType.K8S.getType(), 99, true);
  }

  @Test
  void validateStatusTransitionShouldAllowSameStatus() {
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.ARCHIVED), 
        EnvStatus.ARCHIVED.getType());
    service.validateStatusTransition(environment(EnvCategory.UNIFIED, EnvStatus.CREATING),
        EnvStatus.CREATING.getType());
  }

  @Test
  void validateStatusTransitionShouldFollowProjectEnvironmentRules() {
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.CREATING),
        EnvStatus.ACTIVE.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.CREATING),
        EnvStatus.CREATE_FAILED.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.CREATE_FAILED),
        EnvStatus.CREATING.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.CREATE_FAILED),
        EnvStatus.ARCHIVED.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE),
        EnvStatus.DISABLED.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE),
        EnvStatus.ARCHIVED.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.DISABLED),
        EnvStatus.ACTIVE.getType());
    service.validateStatusTransition(environment(EnvCategory.PROJECT, EnvStatus.DISABLED),
        EnvStatus.ARCHIVED.getType());

    assertStatusInvalid(environment(EnvCategory.PROJECT, EnvStatus.CREATING),
        EnvStatus.DISABLED.getType());
    assertStatusInvalid(environment(EnvCategory.PROJECT, EnvStatus.CREATING),
        EnvStatus.ARCHIVED.getType());
    assertStatusInvalid(environment(EnvCategory.PROJECT, EnvStatus.CREATE_FAILED),
        EnvStatus.ACTIVE.getType());
    assertStatusInvalid(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE),
        EnvStatus.CREATING.getType());
    assertStatusInvalid(environment(EnvCategory.PROJECT, EnvStatus.DISABLED),
        EnvStatus.CREATE_FAILED.getType());
  }

  @Test
  void validateStatusTransitionShouldRejectLeavingArchived() {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.validateStatusTransition(
            environment(EnvCategory.PROJECT, EnvStatus.ARCHIVED), EnvStatus.ACTIVE.getType()));

    assertEquals(ErrorCode.ENVIRONMENT_ARCHIVED.getCode(), exception.getCode());
  }

  @Test
  void validateStatusTransitionShouldOnlyToggleUnifiedEnvironment() {
    service.validateStatusTransition(environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE),
        EnvStatus.DISABLED.getType());
    service.validateStatusTransition(environment(EnvCategory.UNIFIED, EnvStatus.DISABLED),
        EnvStatus.ACTIVE.getType());

    assertStatusInvalid(environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE),
        EnvStatus.ARCHIVED.getType());
    assertStatusInvalid(environment(EnvCategory.UNIFIED, EnvStatus.CREATING),
        EnvStatus.ACTIVE.getType());
    assertStatusInvalid(environment(EnvCategory.UNIFIED, EnvStatus.DISABLED),
        EnvStatus.CREATE_FAILED.getType());
  }

  @Test
  void canManageShouldAllowAdminProjectOwnerAndMembers() {
    List<EnvironmentMemberBO> members = Arrays.asList(member("member-1"), member("member-2"));

    assertTrue(service.canManage(environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE), members,
        "other", true));
    assertFalse(service.canManage(environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE), members,
        "owner-1", false));
    assertTrue(service.canManage(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE), members,
        "owner-1", false));
    assertTrue(service.canManage(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE), members,
        "member-2", false));
    assertFalse(service.canManage(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE), members,
        "stranger", false));
    assertFalse(service.canManage(environment(EnvCategory.PROJECT, EnvStatus.ACTIVE), null,
        "stranger", false));
    assertFalse(service.canManage(environment(null, EnvStatus.ACTIVE), members,
        "owner-1", false));
  }

  @Test
  void canRenewShouldOnlyAllowProjectOwnerOrAdmin() {
    DeployEnvironmentBO project = environment(EnvCategory.PROJECT, EnvStatus.ACTIVE);
    DeployEnvironmentBO unified = environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE);

    assertTrue(service.canRenew(project, "owner-1", false));
    assertTrue(service.canRenew(project, "other", true));
    assertFalse(service.canRenew(project, "member-1", false));
    assertFalse(service.canRenew(unified, "owner-1", true));
  }

  @Test
  void canDeleteShouldAllowAdminOrProjectOwner() {
    DeployEnvironmentBO project = environment(EnvCategory.PROJECT, EnvStatus.ACTIVE);
    DeployEnvironmentBO unified = environment(EnvCategory.UNIFIED, EnvStatus.ACTIVE);

    assertTrue(service.canDelete(project, "owner-1", false));
    assertTrue(service.canDelete(unified, "other", true));
    assertFalse(service.canDelete(project, "member-1", false));
    assertFalse(service.canDelete(unified, "owner-1", false));
  }

  private void assertCodeInvalid(String envCode) {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.validateUnifiedEnvCode(envCode));
    assertEquals(ErrorCode.ENVIRONMENT_CODE_INVALID.getCode(), exception.getCode());
  }

  private void assertVariableKeyInvalid(String key) {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.validateVariableKey(key));
    assertEquals(ErrorCode.ENVIRONMENT_VARIABLE_KEY_INVALID.getCode(), exception.getCode());
  }

  private void assertPortRangeInvalid(String portRange) {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.parsePortRange(portRange));
    assertEquals(ErrorCode.ENVIRONMENT_PORT_RANGE_INVALID.getCode(), exception.getCode());
  }

  private void assertFallbackInvalid(Integer envType, Integer fallbackMode,
      boolean baselineHasRegistry) {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.validateFallbackMode(envType, fallbackMode, baselineHasRegistry));
    assertEquals(ErrorCode.ENVIRONMENT_FALLBACK_INVALID.getCode(), exception.getCode());
  }

  private void assertStatusInvalid(DeployEnvironmentBO environment, Integer targetStatus) {
    ApiException exception = assertThrows(ApiException.class,
        () -> service.validateStatusTransition(environment, targetStatus));
    assertEquals(ErrorCode.ENVIRONMENT_STATUS_INVALID.getCode(), exception.getCode());
  }

  private DeployEnvironmentBO environment(EnvCategory category, EnvStatus status) {
    DeployEnvironmentBO environment = new DeployEnvironmentBO();
    environment.setEnvId("env-1");
    environment.setEnvCategory(category == null ? null : category.getType());
    environment.setEnvStatus(status.getType());
    environment.setOwnerId("owner-1");
    return environment;
  }

  private EnvironmentMemberBO member(String userId) {
    EnvironmentMemberBO member = new EnvironmentMemberBO();
    member.setEnvId("env-1");
    member.setUserId(userId);
    return member;
  }

  private static String repeat(char value, int times) {
    StringBuilder builder = new StringBuilder();
    for (int i = 0; i < times; i++) {
      builder.append(value);
    }
    return builder.toString();
  }
}
