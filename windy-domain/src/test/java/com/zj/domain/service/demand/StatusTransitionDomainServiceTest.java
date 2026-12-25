package com.zj.domain.service.demand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 业务状态迁移矩阵测试：人工与系统动作分离、同状态放行、异常文案与是否已开始判定。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class StatusTransitionDomainServiceTest {

  @Mock
  private IBusinessStatusQueryRepository businessStatusRepository;

  private StatusTransitionDomainService service;

  @BeforeEach
  void setUp() {
    service = new StatusTransitionDomainService(businessStatusRepository);
  }

  @Test
  void canTransitShouldRejectNullArgumentsAndAllowSameStatus() {
    assertFalse(service.canTransit(null, 1, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, null, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 1, null, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 1, 2, null));
    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 3, 3, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 5, 5, StatusAction.SYSTEM_PUSH));
    verifyNoInteractions(businessStatusRepository);
  }

  @Test
  void demandUserTransitionsShouldFollowMatrix() {
    assertEquals(set(2, 6), service.allowedTargets(BusinessStatusType.DEMAND, 1,
        StatusAction.USER_UPDATE));
    assertEquals(set(2, 6), service.allowedTargets(BusinessStatusType.DEMAND, 1,
        StatusAction.BATCH_UPDATE));
    assertEquals(set(3), service.allowedTargets(BusinessStatusType.DEMAND, 2,
        StatusAction.USER_UPDATE));
    assertEquals(set(4), service.allowedTargets(BusinessStatusType.DEMAND, 3,
        StatusAction.USER_UPDATE));
    assertEquals(set(7, 8), service.allowedTargets(BusinessStatusType.DEMAND, 5,
        StatusAction.USER_UPDATE));
    assertEquals(set(3), service.allowedTargets(BusinessStatusType.DEMAND, 7,
        StatusAction.USER_UPDATE));
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND, 4, StatusAction.USER_UPDATE)
        .isEmpty());

    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 1, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 1, 5, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 5, 4, StatusAction.USER_UPDATE));
  }

  @Test
  void demandSystemTransitionsShouldBeIndependentFromUserUpdate() {
    assertEquals(set(3), service.allowedTargets(BusinessStatusType.DEMAND, 1,
        StatusAction.SYSTEM_PUSH));
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND, 2, StatusAction.SYSTEM_PUSH)
        .isEmpty());
    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 1, 3, StatusAction.SYSTEM_PUSH));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 2, 3, StatusAction.SYSTEM_PUSH));

    for (int status = 1; status <= 4; status++) {
      assertEquals(set(5), service.allowedTargets(BusinessStatusType.DEMAND, status,
          StatusAction.SYSTEM_PUBLISH));
      assertTrue(service.canTransit(BusinessStatusType.DEMAND, status, 5,
          StatusAction.SYSTEM_PUBLISH));
    }
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 5, 8, StatusAction.SYSTEM_PUBLISH));
    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 5, 8, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(BusinessStatusType.DEMAND, 6, 5, StatusAction.SYSTEM_PUBLISH));
  }

  @Test
  void bugTransitionsShouldFollowMatrix() {
    assertEquals(set(2), service.allowedTargets(BusinessStatusType.BUG, 1, StatusAction.USER_UPDATE));
    assertEquals(set(3), service.allowedTargets(BusinessStatusType.BUG, 2, StatusAction.USER_UPDATE));
    assertEquals(set(4, 5),
        service.allowedTargets(BusinessStatusType.BUG, 3, StatusAction.BATCH_UPDATE));
    assertEquals(set(2), service.allowedTargets(BusinessStatusType.BUG, 4, StatusAction.USER_UPDATE));
    assertTrue(service.allowedTargets(BusinessStatusType.BUG, 5, StatusAction.USER_UPDATE)
        .isEmpty());

    assertEquals(set(2), service.allowedTargets(BusinessStatusType.BUG, 1,
        StatusAction.SYSTEM_PUSH));
    assertTrue(service.allowedTargets(BusinessStatusType.BUG, 2, StatusAction.SYSTEM_PUSH)
        .isEmpty());

    for (int status = 1; status <= 5; status++) {
      assertTrue(service.canTransit(BusinessStatusType.BUG, status, 6, StatusAction.SYSTEM_PUBLISH));
    }
    assertFalse(service.canTransit(BusinessStatusType.BUG, 1, 6, StatusAction.USER_UPDATE));
  }

  @Test
  void iterationTransitionsShouldFollowMatrix() {
    assertEquals(set(2, 3), service.allowedTargets(BusinessStatusType.ITERATION, 1,
        StatusAction.USER_UPDATE));
    assertEquals(set(4, 3), service.allowedTargets(BusinessStatusType.ITERATION, 2,
        StatusAction.BATCH_UPDATE));
    assertTrue(service.allowedTargets(BusinessStatusType.ITERATION, 3,
        StatusAction.USER_UPDATE).isEmpty());

    assertEquals(set(2), service.allowedTargets(BusinessStatusType.ITERATION, 1,
        StatusAction.AUTO_START));
    assertFalse(service.canTransit(BusinessStatusType.ITERATION, 1, 4,
        StatusAction.AUTO_START));
    assertTrue(service.allowedTargets(BusinessStatusType.ITERATION, 1,
        StatusAction.SYSTEM_PUSH).isEmpty());
    assertTrue(service.allowedTargets(BusinessStatusType.ITERATION, 1,
        StatusAction.SYSTEM_PUBLISH).isEmpty());
  }

  @Test
  void workTransitionsShouldFollowMatrix() {
    assertEquals(set(2), service.allowedTargets(BusinessStatusType.WORK, 1, StatusAction.USER_UPDATE));
    assertEquals(set(3, 4),
        service.allowedTargets(BusinessStatusType.WORK, 2, StatusAction.USER_UPDATE));
    assertEquals(set(2), service.allowedTargets(BusinessStatusType.WORK, 4, StatusAction.USER_UPDATE));

    assertEquals(set(3), service.allowedTargets(BusinessStatusType.WORK, 1,
        StatusAction.SYSTEM_PUBLISH));
    assertEquals(set(3), service.allowedTargets(BusinessStatusType.WORK, 2,
        StatusAction.SYSTEM_PUBLISH));
    assertTrue(service.allowedTargets(BusinessStatusType.WORK, 1, StatusAction.AUTO_START)
        .isEmpty());
  }

  @Test
  void allowedTargetsShouldReturnEmptyForUnknownTypeOrMissingArguments() {
    assertTrue(service.allowedTargets(null, 1, StatusAction.USER_UPDATE).isEmpty());
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND, null, StatusAction.USER_UPDATE)
        .isEmpty());
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND, 1, null).isEmpty());
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND_TAG, 1, StatusAction.USER_UPDATE)
        .isEmpty());
    assertTrue(service.allowedTargets(BusinessStatusType.DEMAND, 99, StatusAction.USER_UPDATE)
        .isEmpty());
    verifyNoInteractions(businessStatusRepository);
  }

  @Test
  void assertCanTransitShouldPassForAllowedTransition() {
    service.assertCanTransit(BusinessStatusType.DEMAND, 1, 2, StatusAction.USER_UPDATE);
    service.assertCanTransit(BusinessStatusType.DEMAND, 3, 3, StatusAction.USER_UPDATE);

    verifyNoInteractions(businessStatusRepository);
  }

  @Test
  void assertCanTransitShouldThrowWithStatusNamesFromRepository() {
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 1))
        .thenReturn(status("未处理"));
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 5))
        .thenReturn(status("已发布"));

    ApiException exception = assertThrows(ApiException.class,
        () -> service.assertCanTransit(BusinessStatusType.DEMAND, 1, 5, StatusAction.USER_UPDATE));

    assertEquals(ErrorCode.STATUS_TRANSITION_ERROR.getCode(), exception.getCode());
    assertEquals(ErrorCode.STATUS_TRANSITION_ERROR.getHttpStatus(), exception.getHttpStatus());
    assertEquals("状态流转不合法：「未处理」不允许变更为「已发布」", exception.getMessage());
  }

  @Test
  void assertCanTransitShouldFallbackToStatusValueWhenDictionaryMissing() {
    BusinessStatusBO blankName = new BusinessStatusBO();
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 1)).thenReturn(null);
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 2)).thenReturn(blankName);

    ApiException exception = assertThrows(ApiException.class,
        () -> service.assertCanTransit(BusinessStatusType.DEMAND, 1, 2, StatusAction.SYSTEM_PUSH));

    assertEquals("状态流转不合法：「1」不允许变更为「2」", exception.getMessage());
  }

  @Test
  void isWorkItemStartedShouldDependOnType() {
    assertFalse(service.isWorkItemStarted(null, 2));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, null));

    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, 1));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, 6));
    for (int status : Arrays.asList(2, 3, 4, 5, 7, 8)) {
      assertTrue(service.isWorkItemStarted(BusinessStatusType.DEMAND, status));
    }

    assertFalse(service.isWorkItemStarted(BusinessStatusType.BUG, 1));
    for (int status : Arrays.asList(2, 3, 4, 5, 6)) {
      assertTrue(service.isWorkItemStarted(BusinessStatusType.BUG, status));
    }

    assertFalse(service.isWorkItemStarted(BusinessStatusType.ITERATION, 2));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.WORK, 2));
    verifyNoInteractions(businessStatusRepository);
  }

  private static BusinessStatusBO status(String name) {
    BusinessStatusBO status = new BusinessStatusBO();
    status.setStatusName(name);
    return status;
  }

  private static Set<Integer> set(Integer... values) {
    return new HashSet<>(Arrays.asList(values));
  }
}
