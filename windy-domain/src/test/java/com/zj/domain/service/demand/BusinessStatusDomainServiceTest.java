package com.zj.domain.service.demand;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.zj.contract.support.exception.ApiException;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.domain.entity.bo.demand.BusinessStatusBO;
import com.zj.domain.entity.enums.BusinessStatusType;
import com.zj.domain.entity.enums.WorkItemType;
import com.zj.domain.repository.demand.IBusinessStatusQueryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 业务状态终态规则测试：operateType 判定与按业务类型抛出不可变更异常。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class BusinessStatusDomainServiceTest {

  @Mock
  private IBusinessStatusQueryRepository businessStatusRepository;

  private BusinessStatusDomainService service;

  @BeforeEach
  void setUp() {
    service = new BusinessStatusDomainService(businessStatusRepository);
  }

  @Test
  void isUnchangeableShouldTreatOperateTypeGreaterThanOneAsTerminal() {
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 1))
        .thenReturn(status(1));
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 2))
        .thenReturn(status(2));
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 6))
        .thenReturn(status(3));
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 7))
        .thenReturn(status(null));

    assertFalse(service.isUnchangeable(BusinessStatusType.DEMAND, 1));
    assertTrue(service.isUnchangeable(BusinessStatusType.DEMAND, 2));
    assertTrue(service.isUnchangeable(BusinessStatusType.DEMAND, 6));
    assertFalse(service.isUnchangeable(BusinessStatusType.DEMAND, 7));
    assertFalse(service.isUnchangeable(BusinessStatusType.DEMAND, 99));
  }

  @Test
  void isUnchangeableByWorkItemTypeShouldDelegateToStatusType() {
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 8))
        .thenReturn(status(2));
    when(businessStatusRepository.getStatus(BusinessStatusType.BUG, 2))
        .thenReturn(status(1));

    assertTrue(service.isUnchangeable(WorkItemType.STORY, 8));
    assertFalse(service.isUnchangeable(WorkItemType.BUG, 2));
    verify(businessStatusRepository).getStatus(BusinessStatusType.DEMAND, 8);
    verify(businessStatusRepository).getStatus(BusinessStatusType.BUG, 2);
  }

  @Test
  void checkEditableShouldPassWhenStatusIsChangeable() {
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 3)).thenReturn(status(1));

    service.checkEditable(BusinessStatusType.DEMAND, 3);

    verify(businessStatusRepository).getStatus(BusinessStatusType.DEMAND, 3);
  }

  @Test
  void checkEditableShouldThrowTypedErrorForEachBusinessType() {
    assertEditableError(BusinessStatusType.DEMAND, ErrorCode.DEMAND_IS_UNCHANGEABLE);
    assertEditableError(BusinessStatusType.BUG, ErrorCode.BUG_IS_UNCHANGEABLE);
    assertEditableError(BusinessStatusType.ITERATION, ErrorCode.ITERATION_UPDATE_UNCHANGEABLE);
    assertEditableError(BusinessStatusType.WORK, ErrorCode.WORK_TASK_IS_UNCHANGEABLE);
    assertEditableError(BusinessStatusType.DEMAND_TAG, ErrorCode.STATUS_UNCHANGEABLE_ERROR);
  }

  @Test
  void checkWorkItemUpdatableShouldDelegateAndThrowByType() {
    when(businessStatusRepository.getStatus(BusinessStatusType.DEMAND, 8)).thenReturn(status(2));

    ApiException exception = assertThrows(ApiException.class,
        () -> service.checkWorkItemUpdatable(WorkItemType.STORY, 8));

    assertEquals(ErrorCode.DEMAND_IS_UNCHANGEABLE.getCode(), exception.getCode());
  }

  private void assertEditableError(BusinessStatusType type, ErrorCode expected) {
    when(businessStatusRepository.getStatus(type, 2)).thenReturn(status(2));

    ApiException exception = assertThrows(ApiException.class,
        () -> service.checkEditable(type, 2));

    assertEquals(expected.getCode(), exception.getCode());
    assertEquals(expected.getHttpStatus(), exception.getHttpStatus());
  }

  private static BusinessStatusBO status(Integer operateType) {
    BusinessStatusBO status = new BusinessStatusBO();
    status.setOperateType(operateType);
    return status;
  }
}
