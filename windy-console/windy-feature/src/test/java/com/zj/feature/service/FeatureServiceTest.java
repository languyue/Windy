package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.common.id.UniqueIdService;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.rpc.IMasterApi;
import com.zj.contract.rpc.IMasterCommand;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.exception.ApiException;
import com.zj.domain.entity.bo.feature.ExecutePointBO;
import com.zj.domain.entity.bo.feature.FeatureInfoBO;
import com.zj.domain.repository.feature.IFeatureCommandRepository;
import com.zj.feature.entity.BatchDeleteDto;
import com.zj.feature.entity.BatchUpdateFeatures;
import com.zj.feature.entity.ExecutePointDto;
import com.zj.feature.entity.FeatureInfoDto;
import com.zj.feature.entity.FeatureNodeDto;
import com.zj.feature.entity.FeatureOrder;
import com.zj.feature.entity.PasteFeatureDto;
import com.zj.feature.entity.TagFilterDto;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 用例服务测试：锁定用例树按 sortOrder 组装、标签过滤补齐祖先节点、删除先清理运行态历史再在事务内清理本域数据、
 * 复制/粘贴时重建父子关系与执行点映射等不变量。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class FeatureServiceTest {

  @Mock
  private ExecutePointService executePointService;

  @Mock
  private TestCaseService testCaseService;

  @Mock
  private TestCaseConfigService testCaseConfigService;

  @Mock
  private FeatureTagService featureTagService;

  @Mock
  private UniqueIdService uniqueIdService;

  @Mock
  private IFeatureCommandRepository featureRepository;

  @Mock
  private IMasterApi masterInvoker;

  @Mock
  private IMasterCommand masterCommand;

  @Mock
  private TransactionTemplate transactionTemplate;

  private FeatureService service;

  @BeforeEach
  void setUp() {
    service = new FeatureService(executePointService, testCaseService, testCaseConfigService,
        featureTagService, uniqueIdService, featureRepository, masterInvoker, masterCommand,
        transactionTemplate);
  }

  @Test
  void getFeatureTreeListShouldBuildTreeOrderedBySortOrder() {
    when(featureRepository.queryFeatureList("c1")).thenReturn(Arrays.asList(
        feature("childB", "用例B", "dir1", 3, null),
        feature("dir1", "目录", null, 1, null),
        feature("childA", "用例A", "dir1", 2, null)));

    List<FeatureNodeDto> roots = service.getFeatureTreeList("c1");

    assertEquals(1, roots.size());
    assertEquals("dir1", roots.get(0).getFeatureId());
    assertEquals(2, roots.get(0).getChildren().size());
    assertEquals("childA", roots.get(0).getChildren().get(0).getFeatureId());
    assertEquals("childB", roots.get(0).getChildren().get(1).getFeatureId());
  }

  @Test
  void getFeatureByIdShouldThrowWhenNotFound() {
    when(featureRepository.getFeatureById("f1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.getFeatureById("f1"));

    assertEquals("Feature.000004", exception.getCode());
    verifyNoInteractions(featureTagService);
  }

  @Test
  void getFeatureByIdShouldReturnDtoWithTags() {
    when(featureRepository.getFeatureById("f1")).thenReturn(feature("f1", "支付用例", null, 1, null));
    when(featureTagService.getFeatureTags("f1")).thenReturn(Arrays.asList("smoke", "p0"));

    FeatureInfoDto dto = service.getFeatureById("f1");

    assertEquals("f1", dto.getFeatureId());
    assertEquals("支付用例", dto.getFeatureName());
    assertEquals(Arrays.asList("smoke", "p0"), dto.getTags());
  }

  @Test
  void createFeatureShouldGenerateIdAndSaveTagsWhenTagsPresent() {
    when(uniqueIdService.getUniqueId()).thenReturn("f-new");
    when(featureRepository.createFeature(any())).thenReturn(true);
    when(featureTagService.batchAddTag("f-new", Arrays.asList("a", "b"))).thenReturn(true);
    FeatureInfoDto dto = new FeatureInfoDto();
    dto.setFeatureName("新用例");
    dto.setTestCaseId("c1");
    dto.setTags(Arrays.asList("a", "b"));

    assertEquals("f-new", service.createFeature(dto));

    ArgumentCaptor<FeatureInfoBO> captor = ArgumentCaptor.forClass(FeatureInfoBO.class);
    verify(featureRepository).createFeature(captor.capture());
    assertEquals("f-new", captor.getValue().getFeatureId());
    verify(featureTagService).batchAddTag("f-new", Arrays.asList("a", "b"));
  }

  @Test
  void createFeatureShouldSkipTagSaveWhenTagsEmpty() {
    when(uniqueIdService.getUniqueId()).thenReturn("f-new");
    when(featureRepository.createFeature(any())).thenReturn(true);
    FeatureInfoDto dto = new FeatureInfoDto();
    dto.setFeatureName("新用例");
    dto.setTags(Collections.emptyList());

    assertEquals("f-new", service.createFeature(dto));

    verifyNoInteractions(featureTagService);
  }

  @Test
  void updateFeatureInfoShouldThrowWhenFeatureNotFound() {
    when(featureRepository.getFeatureById("f1")).thenReturn(null);
    FeatureInfoDto dto = new FeatureInfoDto();
    dto.setFeatureId("f1");

    ApiException exception = assertThrows(ApiException.class, () -> service.updateFeatureInfo(dto));

    assertEquals("Feature.000004", exception.getCode());
    verify(featureRepository, never()).updateFeatureInfo(any());
  }

  @Test
  void updateFeatureInfoShouldUpdateFeaturePointsAndTags() {
    when(featureRepository.getFeatureById("f1")).thenReturn(feature("f1", "原名称", null, 1, null));
    when(featureRepository.updateFeatureInfo(any())).thenReturn(true);
    when(uniqueIdService.getUniqueId()).thenReturn("p-new");
    when(executePointService.createExecutePoint(any())).thenReturn("p-new");
    when(executePointService.updateExecutePoint(any())).thenReturn("p2");
    when(featureTagService.batchUpdateTag("f1", Collections.singletonList("x"))).thenReturn(true);

    ExecutePointDto newPoint = new ExecutePointDto();
    newPoint.setFeatureId("f1");
    ExecutePointDto oldPoint = new ExecutePointDto();
    oldPoint.setPointId("p2");
    oldPoint.setFeatureId("f1");
    FeatureInfoDto dto = new FeatureInfoDto();
    dto.setFeatureId("f1");
    dto.setFeatureName("新名称");
    dto.setTestFeatures(Arrays.asList(newPoint, oldPoint));
    dto.setTags(Collections.singletonList("x"));

    assertEquals("f1", service.updateFeatureInfo(dto));

    assertEquals("p-new", newPoint.getPointId());
    verify(executePointService).createExecutePoint(newPoint);
    verify(executePointService).updateExecutePoint(oldPoint);
    verify(featureTagService).batchUpdateTag("f1", Collections.singletonList("x"));
  }

  @Test
  void updateFeatureInfoShouldThrowWhenAllExecutePointsFailed() {
    when(featureRepository.getFeatureById("f1")).thenReturn(feature("f1", "原名称", null, 1, null));
    when(featureRepository.updateFeatureInfo(any())).thenReturn(true);
    when(executePointService.updateExecutePoint(any())).thenReturn(null);
    ExecutePointDto point = new ExecutePointDto();
    point.setPointId("p2");
    FeatureInfoDto dto = new FeatureInfoDto();
    dto.setFeatureId("f1");
    dto.setTestFeatures(Collections.singletonList(point));

    ApiException exception = assertThrows(ApiException.class, () -> service.updateFeatureInfo(dto));

    assertEquals("Feature.000008", exception.getCode());
    verify(featureTagService, never()).batchUpdateTag(anyString(), any());
  }

  @Test
  void deleteByFeatureIdShouldRejectWhenSubFeaturesExist() {
    when(featureRepository.getSubFeatures("f1"))
        .thenReturn(Collections.singletonList(feature("sub", "子用例", "f1", 1, null)));

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteByFeatureId("f1"));

    assertEquals("Feature.000005", exception.getCode());
    verifyNoInteractions(masterCommand, transactionTemplate);
  }

  @Test
  void deleteByFeatureIdShouldThrowWhenHistoryDeleteFails() {
    when(featureRepository.getSubFeatures("f1")).thenReturn(Collections.emptyList());
    when(masterCommand.deleteFeatureHistoriesByFeatureIds(Collections.singletonList("f1")))
        .thenReturn(false);

    ApiException exception = assertThrows(ApiException.class, () -> service.deleteByFeatureId("f1"));

    assertEquals("Feature.000015", exception.getCode());
    verifyNoInteractions(transactionTemplate);
  }

  @Test
  void deleteByFeatureIdShouldCleanLocalDataInTransaction() {
    when(featureRepository.getSubFeatures("f1")).thenReturn(Collections.emptyList());
    when(masterCommand.deleteFeatureHistoriesByFeatureIds(Collections.singletonList("f1")))
        .thenReturn(true);
    when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
      TransactionCallback<?> callback = invocation.getArgument(0);
      return callback.doInTransaction(null);
    });
    when(featureRepository.deleteByFeatureId("f1")).thenReturn(true);

    assertTrue(service.deleteByFeatureId("f1"));

    verify(executePointService).deleteByFeatureId("f1");
    verify(featureTagService).deleteByFeatureId("f1");
    verify(featureRepository).deleteByFeatureId("f1");
  }

  @Test
  void batchDeleteByFeatureIdShouldReturnFalseWhenFeaturesEmpty() {
    BatchDeleteDto dto = new BatchDeleteDto();
    dto.setFeatures(Collections.emptyList());

    assertFalse(service.batchDeleteByFeatureId(dto));
    assertFalse(service.batchDeleteByFeatureId(new BatchDeleteDto()));
    verifyNoInteractions(masterCommand, transactionTemplate);
  }

  @Test
  void batchDeleteByFeatureIdShouldDeleteHistoriesThenBatchClean() {
    List<String> featureIds = Arrays.asList("f1", "f2");
    BatchDeleteDto dto = new BatchDeleteDto();
    dto.setFeatures(featureIds);
    when(masterCommand.deleteFeatureHistoriesByFeatureIds(featureIds)).thenReturn(true);
    when(transactionTemplate.execute(any())).thenAnswer(invocation -> {
      TransactionCallback<?> callback = invocation.getArgument(0);
      return callback.doInTransaction(null);
    });
    when(featureRepository.batchDeleteByFeatureId(featureIds)).thenReturn(true);

    assertTrue(service.batchDeleteByFeatureId(dto));

    verify(executePointService).deleteByFeatureIds(featureIds);
    verify(featureTagService).deleteByFeatureIds(featureIds);
    verify(featureRepository).batchDeleteByFeatureId(featureIds);
  }

  @Test
  void getFeaturesByTagShouldReturnEmptyWhenNoFeatures() {
    TagFilterDto filter = tagFilter();
    when(featureRepository.queryFeatureList("c1")).thenReturn(Collections.emptyList());

    assertTrue(service.getFeaturesByTag(filter).isEmpty());
    verifyNoInteractions(featureTagService);
  }

  @Test
  void getFeaturesByTagShouldReturnEmptyWhenNoTagMatched() {
    TagFilterDto filter = tagFilter();
    when(featureRepository.queryFeatureList("c1"))
        .thenReturn(Collections.singletonList(feature("f1", "用例", null, 1, null)));
    when(featureTagService.getFeaturesByTag(Collections.singletonList("smoke")))
        .thenReturn(Collections.emptyList());

    assertTrue(service.getFeaturesByTag(filter).isEmpty());
  }

  @Test
  void getFeaturesByTagShouldIncludeMatchedFeaturesAndAllAncestors() {
    TagFilterDto filter = tagFilter();
    when(featureRepository.queryFeatureList("c1")).thenReturn(Arrays.asList(
        feature("root", "根目录", null, 1, null),
        feature("parent", "父目录", "root", 2, null),
        feature("target", "命中用例", "parent", 3, null),
        feature("unrelated", "无关用例", "root", 4, null)));
    when(featureTagService.getFeaturesByTag(Collections.singletonList("smoke")))
        .thenReturn(Collections.singletonList("target"));

    Set<String> featureIds = service.getFeaturesByTag(filter).stream()
        .map(FeatureInfoBO::getFeatureId).collect(Collectors.toSet());

    assertEquals(new HashSet<>(Arrays.asList("root", "parent", "target")), featureIds);
  }

  @Test
  void filterFeaturesByTagShouldBuildTreeFromMatchedAndAncestorFeatures() {
    TagFilterDto filter = tagFilter();
    when(featureRepository.queryFeatureList("c1")).thenReturn(Arrays.asList(
        feature("root", "根目录", null, 1, null),
        feature("parent", "父目录", "root", 2, null),
        feature("target", "命中用例", "parent", 3, null),
        feature("unrelated", "无关用例", "root", 4, null)));
    when(featureTagService.getFeaturesByTag(Collections.singletonList("smoke")))
        .thenReturn(Collections.singletonList("target"));

    List<FeatureNodeDto> roots = service.filterFeaturesByTag(filter);

    assertEquals(1, roots.size());
    assertEquals("root", roots.get(0).getFeatureId());
    assertEquals(1, roots.get(0).getChildren().size());
    assertEquals("parent", roots.get(0).getChildren().get(0).getFeatureId());
    assertEquals(1, roots.get(0).getChildren().get(0).getChildren().size());
    assertEquals("target", roots.get(0).getChildren().get(0).getChildren().get(0).getFeatureId());
  }

  @Test
  void executeFeatureShouldThrowWhenFeatureNotFound() {
    when(featureRepository.getFeatureById("f1")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.executeFeature("f1"));

    assertEquals("Feature.000004", exception.getCode());
    verifyNoInteractions(masterInvoker);
  }

  @Test
  void executeFeatureShouldDispatchFeatureWithFeatureName() {
    when(featureRepository.getFeatureById("f1")).thenReturn(feature("f1", "回归用例", null, 1, null));
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.accepted("r1"));

    assertTrue(service.executeFeature("f1"));

    ArgumentCaptor<DispatchTaskModel> captor = ArgumentCaptor.forClass(DispatchTaskModel.class);
    verify(masterInvoker).runFeatureTask(captor.capture());
    DispatchTaskModel model = captor.getValue();
    assertEquals(LogType.FEATURE.getType(), model.getType());
    assertEquals(Collections.singletonList("f1"), model.getSourceIds());
    assertEquals("回归用例", model.getSourceName());
  }

  @Test
  void executeFeatureShouldThrowWhenDispatchRejected() {
    when(featureRepository.getFeatureById("f1")).thenReturn(feature("f1", "回归用例", null, 1, null));
    when(masterInvoker.runFeatureTask(any())).thenReturn(FeatureDispatchResult.rejected("busy"));

    ApiException exception = assertThrows(ApiException.class, () -> service.executeFeature("f1"));

    assertEquals("Feature.000012", exception.getCode());
  }

  @Test
  void pasteFeaturesShouldThrowWhenTargetFeatureNotFound() {
    PasteFeatureDto paste = new PasteFeatureDto();
    paste.setTargetFeature("target");
    paste.setFeatureIds(Collections.singletonList("f1"));
    when(featureRepository.getFeatureById("target")).thenReturn(null);

    ApiException exception = assertThrows(ApiException.class, () -> service.pasteFeatures(paste));

    assertEquals("Feature.000004", exception.getCode());
    verifyNoInteractions(executePointService, uniqueIdService);
  }

  @Test
  @SuppressWarnings("unchecked")
  void pasteFeaturesShouldCopyPointsAndFeaturesUnderTarget() {
    FeatureInfoBO target = feature("target", "目标目录", null, 1, null);
    target.setTestCaseId("c1");
    when(featureRepository.getFeatureById("target")).thenReturn(target);

    ExecutePointBO point = new ExecutePointBO();
    point.setPointId("old-p");
    point.setFeatureId("f1");
    when(executePointService.getExecutePointByFeatureIds(Collections.singletonList("f1")))
        .thenReturn(Collections.singletonList(point));

    FeatureInfoBO source = feature("f1", "原用例", "old-parent", 2, null);
    source.setId(99L);
    source.setTestCaseId("old-case");
    when(featureRepository.queryFeatureList(Collections.singletonList("f1")))
        .thenReturn(Collections.singletonList(source));
    when(uniqueIdService.getUniqueId()).thenReturn("new-f", "new-p");
    when(executePointService.saveBatch(anyList())).thenReturn(true);
    when(featureRepository.saveBatch(anyList())).thenReturn(true);

    PasteFeatureDto paste = new PasteFeatureDto();
    paste.setTargetFeature("target");
    paste.setFeatureIds(Collections.singletonList("f1"));

    assertTrue(service.pasteFeatures(paste));

    ArgumentCaptor<List<ExecutePointBO>> pointCaptor = ArgumentCaptor.forClass(List.class);
    verify(executePointService).saveBatch(pointCaptor.capture());
    ExecutePointBO copiedPoint = pointCaptor.getValue().get(0);
    assertEquals("new-p", copiedPoint.getPointId());
    assertEquals("new-f", copiedPoint.getFeatureId());
    assertNull(copiedPoint.getId());

    ArgumentCaptor<List<FeatureInfoBO>> featureCaptor = ArgumentCaptor.forClass(List.class);
    verify(featureRepository).saveBatch(featureCaptor.capture());
    FeatureInfoBO copiedFeature = featureCaptor.getValue().get(0);
    assertEquals("new-f", copiedFeature.getFeatureId());
    assertEquals("原用例  Copy", copiedFeature.getFeatureName());
    assertEquals("target", copiedFeature.getParentId());
    assertEquals("c1", copiedFeature.getTestCaseId());
    assertNull(copiedFeature.getId());
  }

  @Test
  void batchUpdateFeaturesShouldMapOrdersToExistingFeatureIds() {
    FeatureInfoBO existing1 = feature("f1", "用例1", null, 1, null);
    existing1.setId(11L);
    FeatureInfoBO existing2 = feature("f2", "用例2", null, 2, null);
    existing2.setId(22L);
    when(featureRepository.queryFeatureList(Arrays.asList("f1", "f2")))
        .thenReturn(Arrays.asList(existing1, existing2));
    when(featureRepository.batchUpdate(anyList())).thenReturn(true);
    BatchUpdateFeatures batch = new BatchUpdateFeatures();
    FeatureOrder order1 = new FeatureOrder();
    order1.setFeatureId("f1");
    order1.setSortOrder(5);
    FeatureOrder order2 = new FeatureOrder();
    order2.setFeatureId("f2");
    order2.setSortOrder(7);
    order2.setParentId("dir");
    batch.setFeatureOrders(Arrays.asList(order1, order2));

    assertTrue(service.batchUpdateFeatures(batch));

    ArgumentCaptor<List<FeatureInfoBO>> captor = ArgumentCaptor.forClass(List.class);
    verify(featureRepository).batchUpdate(captor.capture());
    List<FeatureInfoBO> updated = captor.getValue();
    assertEquals(2, updated.size());
    assertEquals(11L, updated.get(0).getId());
    assertEquals(5, updated.get(0).getSortOrder());
    assertEquals(22L, updated.get(1).getId());
    assertEquals("dir", updated.get(1).getParentId());
    assertEquals(7, updated.get(1).getSortOrder());
  }

  private TagFilterDto tagFilter() {
    TagFilterDto filter = new TagFilterDto();
    filter.setTestCaseId("c1");
    filter.setTags(Collections.singletonList("smoke"));
    return filter;
  }

  private FeatureInfoBO feature(String featureId, String featureName, String parentId, Integer sortOrder,
      Integer status) {
    FeatureInfoBO feature = new FeatureInfoBO();
    feature.setFeatureId(featureId);
    feature.setFeatureName(featureName);
    feature.setParentId(parentId);
    feature.setSortOrder(sortOrder);
    feature.setStatus(status);
    return feature;
  }
}
