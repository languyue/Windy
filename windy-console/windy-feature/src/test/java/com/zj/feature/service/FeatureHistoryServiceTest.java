package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.contract.rpc.IMasterCommand;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.repository.feature.IFeatureHistoryQueryRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 用例执行历史服务测试：锁定写操作统一下发 master 命令、空批量删除直接成功不调用远端。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class FeatureHistoryServiceTest {

  @Mock
  private IFeatureHistoryQueryRepository featureHistoryRepository;

  @Mock
  private IMasterCommand masterCommand;

  private FeatureHistoryService service;

  @BeforeEach
  void setUp() {
    service = new FeatureHistoryService(featureHistoryRepository, masterCommand);
  }

  @Test
  void featureHistoriesShouldDelegateToRepository() {
    List<FeatureHistoryBO> histories = Collections.singletonList(new FeatureHistoryBO());
    when(featureHistoryRepository.featureHistories("f1")).thenReturn(histories);

    assertEquals(histories, service.featureHistories("f1"));
  }

  @Test
  void deleteHistoryShouldDelegateToMaster() {
    when(masterCommand.deleteFeatureHistory("h1")).thenReturn(true);

    assertTrue(service.deleteHistory("h1"));
  }

  @Test
  void batchDeleteHistoriesShouldReturnTrueForEmptyInput() {
    assertTrue(service.batchDeleteHistories(null));
    assertTrue(service.batchDeleteHistories(Collections.emptyList()));

    verifyNoInteractions(masterCommand);
  }

  @Test
  void batchDeleteHistoriesShouldDelegateToMaster() {
    when(masterCommand.deleteFeatureHistories(Arrays.asList("h1", "h2"))).thenReturn(true);

    assertTrue(service.batchDeleteHistories(Arrays.asList("h1", "h2")));

    verify(masterCommand).deleteFeatureHistories(Arrays.asList("h1", "h2"));
  }

  @Test
  void getHistoriesShouldQueryByTaskRecordId() {
    List<FeatureHistoryBO> histories = Collections.singletonList(new FeatureHistoryBO());
    when(featureHistoryRepository.getHistoriesByTaskRecordId("r1")).thenReturn(histories);

    assertEquals(histories, service.getHistories("r1"));
  }
}
