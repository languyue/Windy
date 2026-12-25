package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.domain.entity.bo.feature.TestCaseConfigBO;
import com.zj.domain.repository.feature.ITestCaseConfigCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 测试集全局变量配置服务测试：锁定空列表不落库、新增时填充配置ID与时间戳并按保存成功数计数。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class TestCaseConfigServiceTest {

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private ITestCaseConfigCommandRepository testCaseConfigRepository;

  private TestCaseConfigService service;

  @BeforeEach
  void setUp() {
    service = new TestCaseConfigService(uniqueIdService, testCaseConfigRepository);
  }

  @Test
  void addCaseConfigsShouldReturnZeroWhenEmpty() {
    assertEquals(0, service.addCaseConfigs(Collections.emptyList()));
    assertEquals(0, service.addCaseConfigs(null));

    verifyNoInteractions(uniqueIdService, testCaseConfigRepository);
  }

  @Test
  void addCaseConfigsShouldFillIdsAndCountSuccessfulSaves() {
    when(uniqueIdService.getUniqueId()).thenReturn("cfg1", "cfg2");
    when(testCaseConfigRepository.saveConfig(any())).thenReturn(true, false);
    TestCaseConfigBO first = new TestCaseConfigBO();
    TestCaseConfigBO second = new TestCaseConfigBO();

    Integer saved = service.addCaseConfigs(Arrays.asList(first, second));

    assertEquals(1, saved);
    assertEquals("cfg1", first.getConfigId());
    assertEquals("cfg2", second.getConfigId());
    assertNotNull(first.getCreateTime());
    assertNotNull(first.getUpdateTime());
    verify(testCaseConfigRepository, times(2)).saveConfig(any());
  }

  @Test
  void updateCaseConfigsShouldReturnFalseWhenNull() {
    assertFalse(service.updateCaseConfigs(null));

    verifyNoInteractions(testCaseConfigRepository);
  }

  @Test
  void updateCaseConfigsShouldDelegate() {
    TestCaseConfigBO config = new TestCaseConfigBO();
    when(testCaseConfigRepository.updateCaseConfig(config)).thenReturn(true);

    assertTrue(service.updateCaseConfigs(config));
  }

  @Test
  void getTestCaseConfigsShouldDelegate() {
    List<TestCaseConfigBO> configs = Collections.singletonList(new TestCaseConfigBO());
    when(testCaseConfigRepository.getCaseConfigs("c1")).thenReturn(configs);

    assertEquals(configs, service.getTestCaseConfigs("c1"));
  }

  @Test
  void deleteCaseConfigShouldDelegate() {
    when(testCaseConfigRepository.deleteCaseConfig("cfg1")).thenReturn(true);

    assertTrue(service.deleteCaseConfig("cfg1"));
  }
}
