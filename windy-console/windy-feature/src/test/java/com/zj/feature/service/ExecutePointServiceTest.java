package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.enums.CompareType;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.feature.CompareDefine;
import com.zj.contract.model.feature.ExecutorUnit;
import com.zj.contract.model.feature.VariableDefine;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.feature.ExecutePointBO;
import com.zj.domain.entity.bo.feature.ExecuteTemplateBO;
import com.zj.domain.entity.bo.service.MicroserviceBO;
import com.zj.domain.repository.feature.IExecutePointCommandRepository;
import com.zj.domain.repository.feature.IExecuteTemplateQueryRepository;
import com.zj.domain.repository.service.IMicroServiceQueryRepository;
import com.zj.feature.entity.CompareOperator;
import com.zj.feature.entity.ExecutePointDto;
import com.zj.feature.entity.ExecutePointTemplate;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 执行点服务测试：锁定 DTO/BO 转换、批量新增时缺失创建已存在更新、比较操作符枚举映射，
 * 以及执行点模板查询的三层缺失校验与微服务名称回填等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class ExecutePointServiceTest {

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IExecutePointCommandRepository executePointRepository;

  @Mock
  private IExecuteTemplateQueryRepository templateRepository;

  @Mock
  private IMicroServiceQueryRepository microServiceRepository;

  private ExecutePointService service;

  @BeforeEach
  void setUp() {
    service = new ExecutePointService(uniqueIdService, executePointRepository, templateRepository,
        microServiceRepository);
  }

  @Test
  void toExecutePointShouldCopyAllDtoFields() {
    List<CompareDefine> compareDefines = Collections.singletonList(new CompareDefine());
    List<VariableDefine> variableDefines = Collections.singletonList(new VariableDefine());
    ExecutorUnit executorUnit = new ExecutorUnit();
    ExecutePointDto dto = new ExecutePointDto();
    dto.setFeatureId("f1");
    dto.setPointId("p0");
    dto.setDescription("desc");
    dto.setSortOrder(3);
    dto.setTemplateId("tpl1");
    dto.setTestStage(2);
    dto.setExecuteType(1);
    dto.setCompareDefine(compareDefines);
    dto.setVariableDefine(variableDefines);
    dto.setExecutorUnit(executorUnit);

    ExecutePointBO point = service.toExecutePoint(dto);

    assertEquals("f1", point.getFeatureId());
    assertEquals("p0", point.getPointId());
    assertEquals("desc", point.getDescription());
    assertEquals(3, point.getSortOrder());
    assertEquals("tpl1", point.getTemplateId());
    assertEquals(2, point.getTestStage());
    assertEquals(1, point.getExecuteType());
    assertSame(compareDefines, point.getCompareDefines());
    assertSame(variableDefines, point.getVariableDefines());
    assertSame(executorUnit, point.getExecutorUnit());
  }

  @Test
  void createExecutePointShouldGenerateIdAndSave() {
    when(uniqueIdService.getUniqueId()).thenReturn("p-new");
    when(executePointRepository.saveExecutePoint(any())).thenReturn(true);
    ExecutePointDto dto = new ExecutePointDto();
    dto.setFeatureId("f1");

    assertEquals("p-new", service.createExecutePoint(dto));

    ArgumentCaptor<ExecutePointBO> captor = ArgumentCaptor.forClass(ExecutePointBO.class);
    verify(executePointRepository).saveExecutePoint(captor.capture());
    assertEquals("p-new", captor.getValue().getPointId());
    assertEquals("f1", captor.getValue().getFeatureId());
  }

  @Test
  void updateExecutePointShouldReturnNullWhenPointMissing() {
    when(executePointRepository.getExecutePoint("p1")).thenReturn(null);
    ExecutePointDto dto = new ExecutePointDto();
    dto.setPointId("p1");

    assertNull(service.updateExecutePoint(dto));

    verify(executePointRepository, never()).updateExecutePoint(any());
  }

  @Test
  void updateExecutePointShouldUpdateMutableFieldsAndKeepIdentity() {
    ExecutePointBO existing = point("p1");
    existing.setFeatureId("f1");
    existing.setTemplateId("tpl1");
    when(executePointRepository.getExecutePoint("p1")).thenReturn(existing);
    when(executePointRepository.updateExecutePoint(any())).thenReturn(true);
    List<CompareDefine> compareDefines = Collections.singletonList(new CompareDefine());
    List<VariableDefine> variableDefines = Collections.singletonList(new VariableDefine());
    ExecutorUnit executorUnit = new ExecutorUnit();
    ExecutePointDto dto = new ExecutePointDto();
    dto.setPointId("p1");
    dto.setTestStage(3);
    dto.setDescription("new desc");
    dto.setSortOrder(9);
    dto.setExecuteType(2);
    dto.setExecutorUnit(executorUnit);
    dto.setCompareDefine(compareDefines);
    dto.setVariableDefine(variableDefines);

    assertEquals("p1", service.updateExecutePoint(dto));

    ArgumentCaptor<ExecutePointBO> captor = ArgumentCaptor.forClass(ExecutePointBO.class);
    verify(executePointRepository).updateExecutePoint(captor.capture());
    ExecutePointBO updated = captor.getValue();
    assertEquals("p1", updated.getPointId());
    assertEquals("f1", updated.getFeatureId());
    assertEquals("tpl1", updated.getTemplateId());
    assertEquals(3, updated.getTestStage());
    assertEquals("new desc", updated.getDescription());
    assertEquals(9, updated.getSortOrder());
    assertEquals(2, updated.getExecuteType());
    assertSame(executorUnit, updated.getExecutorUnit());
    assertSame(compareDefines, updated.getCompareDefines());
    assertSame(variableDefines, updated.getVariableDefines());
    assertNotNull(updated.getUpdateTime());
  }

  @Test
  void batchAddTestFeatureShouldCreateMissingAndUpdateExisting() {
    when(executePointRepository.getExecutePoint("p1")).thenReturn(null);
    when(executePointRepository.getExecutePoint("p2")).thenReturn(point("p2"));
    when(uniqueIdService.getUniqueId()).thenReturn("p-new");
    when(executePointRepository.saveExecutePoint(any())).thenReturn(true);
    when(executePointRepository.updateExecutePoint(any())).thenReturn(true);
    ExecutePointDto toCreate = new ExecutePointDto();
    toCreate.setPointId("p1");
    toCreate.setFeatureId("f1");
    ExecutePointDto toUpdate = new ExecutePointDto();
    toUpdate.setPointId("p2");
    toUpdate.setDescription("updated");

    service.batchAddTestFeature(Arrays.asList(toCreate, toUpdate));

    ArgumentCaptor<ExecutePointBO> createCaptor = ArgumentCaptor.forClass(ExecutePointBO.class);
    verify(executePointRepository).saveExecutePoint(createCaptor.capture());
    assertEquals("p-new", createCaptor.getValue().getPointId());
    ArgumentCaptor<ExecutePointBO> updateCaptor = ArgumentCaptor.forClass(ExecutePointBO.class);
    verify(executePointRepository).updateExecutePoint(updateCaptor.capture());
    assertEquals("p2", updateCaptor.getValue().getPointId());
    assertEquals("updated", updateCaptor.getValue().getDescription());
  }

  @Test
  void batchAddTestFeatureShouldIgnoreEmptyList() {
    service.batchAddTestFeature(Collections.emptyList());
    service.batchAddTestFeature(null);

    verifyNoInteractions(executePointRepository, uniqueIdService);
  }

  @Test
  void queryExecutePointOperatorsShouldMapAllCompareTypes() {
    List<CompareOperator> operators = service.queryExecutePointOperators();

    assertEquals(CompareType.values().length, operators.size());
    assertTrue(operators.stream().anyMatch(
        operator -> "=".equals(operator.getOperator()) && "等于".equals(operator.getDescription())));
    assertTrue(operators.stream().anyMatch(
        operator -> "json_equal".equals(operator.getOperator())));
  }

  @Test
  void queryPointTemplateShouldThrowWhenPointMissing() {
    when(executePointRepository.getExecutePoint("p1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.queryPointTemplate("p1"));

    assertEquals("Feature.000003", exception.getCode());
    verifyNoInteractions(templateRepository, microServiceRepository);
  }

  @Test
  void queryPointTemplateShouldThrowWhenTemplateIdBlank() {
    ExecutePointBO point = point("p1");
    point.setTemplateId(" ");
    when(executePointRepository.getExecutePoint("p1")).thenReturn(point);

    ApiException exception = assertThrows(ApiException.class, () -> service.queryPointTemplate("p1"));

    assertEquals("Feature.000007", exception.getCode());
    verifyNoInteractions(templateRepository, microServiceRepository);
  }

  @Test
  void queryPointTemplateShouldThrowWhenTemplateMissing() {
    ExecutePointBO point = point("p1");
    point.setTemplateId("tpl1");
    when(executePointRepository.getExecutePoint("p1")).thenReturn(point);
    when(templateRepository.getExecuteTemplate("tpl1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.queryPointTemplate("p1"));

    assertEquals("Feature.000007", exception.getCode());
    verifyNoInteractions(microServiceRepository);
  }

  @Test
  void queryPointTemplateShouldAssembleTemplateWithMicroserviceName() {
    ExecutePointBO point = point("p1");
    point.setTemplateId("tpl1");
    when(executePointRepository.getExecutePoint("p1")).thenReturn(point);
    ExecuteTemplateBO template = new ExecuteTemplateBO();
    template.setInvokeType(1);
    template.setService("request-service");
    template.setMethod("GET");
    template.setDescription("模板描述");
    template.setOwner("svc1");
    when(templateRepository.getExecuteTemplate("tpl1")).thenReturn(template);
    MicroserviceBO microservice = new MicroserviceBO();
    microservice.setServiceName("订单服务");
    when(microServiceRepository.queryServiceDetail("svc1")).thenReturn(microservice);

    ExecutePointTemplate result = service.queryPointTemplate("p1");

    assertEquals(1, result.getInvokeType());
    assertEquals("request-service", result.getRequest());
    assertEquals("GET", result.getMethod());
    assertEquals("模板描述", result.getDescription());
    assertEquals("订单服务", result.getService());
  }

  @Test
  void queryPointTemplateShouldLeaveServiceUnsetWhenMicroserviceMissing() {
    ExecutePointBO point = point("p1");
    point.setTemplateId("tpl1");
    when(executePointRepository.getExecutePoint("p1")).thenReturn(point);
    ExecuteTemplateBO template = new ExecuteTemplateBO();
    template.setOwner("svc1");
    when(templateRepository.getExecuteTemplate("tpl1")).thenReturn(template);
    when(microServiceRepository.queryServiceDetail("svc1")).thenReturn(null);

    ExecutePointTemplate result = service.queryPointTemplate("p1");

    assertNull(result.getService());
  }

  @Test
  void getExecutePointsByFeatureIdShouldMapAndSortBySortOrder() {
    ExecutePointBO second = point("p2");
    second.setFeatureId("f1");
    second.setSortOrder(2);
    second.setDescription("second");
    ExecutePointBO first = point("p1");
    first.setFeatureId("f1");
    first.setSortOrder(1);
    first.setDescription("first");
    when(executePointRepository.getExecutePointByFeatureId("f1")).thenReturn(Arrays.asList(second, first));

    List<ExecutePointDto> points = service.getExecutePointsByFeatureId("f1");

    assertEquals(2, points.size());
    assertEquals("p1", points.get(0).getPointId());
    assertEquals("first", points.get(0).getDescription());
    assertEquals("p2", points.get(1).getPointId());
  }

  @Test
  void deleteByFeatureIdsShouldReturnTrueForEmptyInput() {
    assertTrue(service.deleteByFeatureIds(Collections.emptyList()));
    assertTrue(service.deleteByFeatureIds(null));

    verifyNoInteractions(executePointRepository);
  }

  @Test
  @SuppressWarnings("unchecked")
  void saveBatchShouldDelegateToRepository() {
    when(executePointRepository.batchSavePoints(anyList())).thenReturn(true);
    List<ExecutePointBO> points = Collections.singletonList(point("p1"));

    assertTrue(service.saveBatch(points));

    verify(executePointRepository).batchSavePoints(points);
  }

  private ExecutePointBO point(String pointId) {
    ExecutePointBO point = new ExecutePointBO();
    point.setPointId(pointId);
    return point;
  }
}
