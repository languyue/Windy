package com.zj.arch;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.StatusAction;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import com.zj.domain.service.demand.StatusTransitionDomainService;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 业务状态迁移矩阵守卫：验收后置链路与系统动作边界。
 *
 * @author guyuelan
 */
public class StatusTransitionMatrixTest {

  private final StatusTransitionDomainService service =
      new StatusTransitionDomainService(new StubBusinessStatusRepository());

  @Test
  void demandTransitionsFollowAcceptanceFlow() {
    BusinessStatusType type = BusinessStatusType.DEMAND;
    assertTrue(service.canTransit(type, 1, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 1, 6, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 2, 3, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 3, 4, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 5, 7, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 5, 8, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 7, 3, StatusAction.USER_UPDATE));

    assertFalse(service.canTransit(type, 1, 3, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 4, 5, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 7, 5, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 8, 7, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 6, 3, StatusAction.USER_UPDATE));

    assertTrue(service.canTransit(type, 1, 3, StatusAction.SYSTEM_PUSH));
    assertFalse(service.canTransit(type, 2, 3, StatusAction.SYSTEM_PUSH));

    assertTrue(service.canTransit(type, 1, 5, StatusAction.SYSTEM_PUBLISH));
    assertTrue(service.canTransit(type, 4, 5, StatusAction.SYSTEM_PUBLISH));
    assertFalse(service.canTransit(type, 5, 8, StatusAction.SYSTEM_PUBLISH));
    assertFalse(service.canTransit(type, 7, 5, StatusAction.SYSTEM_PUBLISH));
    assertFalse(service.canTransit(type, 8, 5, StatusAction.SYSTEM_PUBLISH));
  }

  @Test
  void bugTransitionsFollowPublishFlow() {
    BusinessStatusType type = BusinessStatusType.BUG;
    assertTrue(service.canTransit(type, 1, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 2, 3, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 3, 4, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 3, 5, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(type, 4, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 5, 6, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 1, 3, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(type, 6, 2, StatusAction.USER_UPDATE));

    assertTrue(service.canTransit(type, 1, 2, StatusAction.SYSTEM_PUSH));
    assertTrue(service.canTransit(type, 1, 6, StatusAction.SYSTEM_PUBLISH));
    assertTrue(service.canTransit(type, 5, 6, StatusAction.SYSTEM_PUBLISH));
    assertFalse(service.canTransit(type, 6, 2, StatusAction.SYSTEM_PUBLISH));
  }

  @Test
  void iterationAndWorkTaskTransitionsKeepTerminalLocked() {
    BusinessStatusType iteration = BusinessStatusType.ITERATION;
    assertTrue(service.canTransit(iteration, 1, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(iteration, 1, 3, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(iteration, 2, 4, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(iteration, 2, 3, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(iteration, 1, 4, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(iteration, 3, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(iteration, 4, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(iteration, 1, 2, StatusAction.AUTO_START));
    assertFalse(service.canTransit(iteration, 1, 3, StatusAction.AUTO_START));
    assertFalse(service.canTransit(iteration, 2, 4, StatusAction.AUTO_START));

    BusinessStatusType work = BusinessStatusType.WORK;
    assertTrue(service.canTransit(work, 1, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(work, 2, 3, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(work, 2, 4, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(work, 4, 2, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(work, 1, 4, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(work, 4, 3, StatusAction.USER_UPDATE));
    assertFalse(service.canTransit(work, 3, 2, StatusAction.USER_UPDATE));
    assertTrue(service.canTransit(work, 1, 3, StatusAction.SYSTEM_PUBLISH));
    assertTrue(service.canTransit(work, 2, 3, StatusAction.SYSTEM_PUBLISH));
    assertFalse(service.canTransit(work, 4, 3, StatusAction.SYSTEM_PUBLISH));
  }

  @Test
  void workItemStartedStatusTriggersIterationAutoStart() {
    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, 1));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, 6));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.DEMAND, 2));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.DEMAND, 3));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.DEMAND, 5));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.DEMAND, 8));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.BUG, 1));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.BUG, 2));
    assertTrue(service.isWorkItemStarted(BusinessStatusType.BUG, 6));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.ITERATION, 2));
    assertFalse(service.isWorkItemStarted(BusinessStatusType.DEMAND, null));
  }

  @Test
  void sameStatusIsNoopAndInvalidTransitionThrows() {
    assertTrue(service.canTransit(BusinessStatusType.DEMAND, 5, 5, StatusAction.USER_UPDATE));
    assertDoesNotThrow(() -> service.assertCanTransit(BusinessStatusType.DEMAND, 4, 5,
        StatusAction.SYSTEM_PUBLISH));
    ApiException exception = assertThrows(ApiException.class, () ->
        service.assertCanTransit(BusinessStatusType.DEMAND, 1, 8, StatusAction.USER_UPDATE));
    assertEquals(ErrorCode.STATUS_TRANSITION_ERROR.getCode(), exception.getCode());
    assertTrue(exception.getMsg().contains("「1」不允许变更为「8」"));
  }

  private static class StubBusinessStatusRepository implements IBusinessStatusQueryRepository {
    @Override
    public List<BusinessStatusBO> getDemandStatuses() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getIterationStatuses() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getBugStatuses() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getWorkTaskStatuses() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getDemandTags() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getBugTags() {
      return Collections.emptyList();
    }

    @Override
    public List<BusinessStatusBO> getCustomerValues() {
      return Collections.emptyList();
    }

    @Override
    public BusinessStatusBO getStatus(BusinessStatusType type, Integer value) {
      return null;
    }
  }
}
