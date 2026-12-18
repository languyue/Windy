package com.zj.remote.digest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.zj.common.digest.DigestFailure;
import com.zj.common.digest.Outcome;
import com.zj.contract.support.exception.CommonException;
import org.junit.jupiter.api.Test;

/**
 * 契约异常到摘要错误信息的映射守卫。
 *
 * @author guyuelan
 */
public class ContractDigestErrorMapperTest {

  private final ContractDigestErrorMapper mapper = new ContractDigestErrorMapper();

  @Test
  void commonExceptionShouldSplitRejectAndFailureByHttpStatus() {
    DigestFailure reject = mapper.map(new CommonException("Demand.000004", "需求不存在", 404));
    assertEquals(Outcome.REJECT, reject.getOutcome());
    assertEquals("Demand.000004", reject.getCode());
    assertEquals("需求不存在", reject.getMessage());

    DigestFailure failure = mapper.map(new CommonException("Demand.000002", "创建需求失败", 500));
    assertEquals(Outcome.FAILURE, failure.getOutcome());
    assertEquals("Demand.000002", failure.getCode());
  }

  @Test
  void unknownExceptionShouldReturnNull() {
    assertNull(mapper.map(new IllegalStateException("boom")));
    assertNull(mapper.map(null));
  }
}
