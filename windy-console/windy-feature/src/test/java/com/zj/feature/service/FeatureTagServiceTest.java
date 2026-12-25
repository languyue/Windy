package com.zj.feature.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.zj.domain.entity.bo.feature.FeatureTagBO;
import com.zj.domain.repository.feature.IFeatureTagCommandRepository;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * 用例标签服务测试：锁定标签去重落库、空标签不覆盖旧标签的更新语义，以及查询结果到标签/用例ID的映射。
 *
 * @author guyuelan
 */
@ExtendWith(MockitoExtension.class)
public class FeatureTagServiceTest {

  @Mock
  private IFeatureTagCommandRepository featureTagRepository;

  private FeatureTagService service;

  @BeforeEach
  void setUp() {
    service = new FeatureTagService(featureTagRepository);
  }

  @Test
  @SuppressWarnings("unchecked")
  void batchAddTagShouldDeduplicateTagsAndFillFeatureId() {
    when(featureTagRepository.saveBatchTag(anyList())).thenReturn(true);

    assertTrue(service.batchAddTag("f1", Arrays.asList("tagA", "tagB", "tagA")));

    ArgumentCaptor<List<FeatureTagBO>> captor = ArgumentCaptor.forClass(List.class);
    verify(featureTagRepository).saveBatchTag(captor.capture());
    List<FeatureTagBO> saved = captor.getValue();
    assertEquals(2, saved.size());
    assertEquals("tagA", saved.get(0).getTagValue());
    assertEquals("tagB", saved.get(1).getTagValue());
    assertEquals("f1", saved.get(0).getFeatureId());
    assertNotNull(saved.get(0).getCreateTime());
  }

  @Test
  void batchAddTagShouldDelegateEmptyTags() {
    when(featureTagRepository.saveBatchTag(Collections.emptyList())).thenReturn(false);

    assertFalse(service.batchAddTag("f1", Collections.emptyList()));
  }

  @Test
  void batchUpdateTagShouldReturnFalseAndKeepOldTagsWhenTagsEmpty() {
    assertFalse(service.batchUpdateTag("f1", Collections.emptyList()));
    assertFalse(service.batchUpdateTag("f1", null));

    verifyNoInteractions(featureTagRepository);
  }

  @Test
  void batchUpdateTagShouldDeleteOldTagsBeforeSavingNewOnes() {
    when(featureTagRepository.deleteByFeatureId("f1")).thenReturn(true);
    when(featureTagRepository.saveBatchTag(anyList())).thenReturn(true);

    assertTrue(service.batchUpdateTag("f1", Arrays.asList("new1", "new2")));

    InOrder order = inOrder(featureTagRepository);
    order.verify(featureTagRepository).deleteByFeatureId("f1");
    order.verify(featureTagRepository).saveBatchTag(anyList());
  }

  @Test
  void deleteByFeatureIdShouldDelegate() {
    when(featureTagRepository.deleteByFeatureId("f1")).thenReturn(true);

    assertTrue(service.deleteByFeatureId("f1"));
  }

  @Test
  void deleteByFeatureIdsShouldReturnTrueForEmptyInput() {
    assertTrue(service.deleteByFeatureIds(null));
    assertTrue(service.deleteByFeatureIds(Collections.emptyList()));

    verifyNoInteractions(featureTagRepository);
  }

  @Test
  void deleteByFeatureIdsShouldDelegate() {
    when(featureTagRepository.deleteByFeatureIds(Arrays.asList("f1", "f2"))).thenReturn(true);

    assertTrue(service.deleteByFeatureIds(Arrays.asList("f1", "f2")));
  }

  @Test
  void getFeatureTagsShouldReturnEmptyWhenNoTags() {
    when(featureTagRepository.getFeatureTags("f1")).thenReturn(null);
    assertTrue(service.getFeatureTags("f1").isEmpty());

    when(featureTagRepository.getFeatureTags("f2")).thenReturn(Collections.emptyList());
    assertTrue(service.getFeatureTags("f2").isEmpty());
  }

  @Test
  void getFeatureTagsShouldMapTagValues() {
    when(featureTagRepository.getFeatureTags("f1")).thenReturn(Arrays.asList(tag("f1", "a"), tag("f1", "b")));

    assertEquals(Arrays.asList("a", "b"), service.getFeatureTags("f1"));
  }

  @Test
  void getFeaturesByTagShouldReturnEmptyWhenNoRecords() {
    when(featureTagRepository.getFeaturesByTag(Collections.singletonList("a")))
        .thenReturn(Collections.emptyList());

    assertTrue(service.getFeaturesByTag(Collections.singletonList("a")).isEmpty());
  }

  @Test
  void getFeaturesByTagShouldMapFeatureIds() {
    when(featureTagRepository.getFeaturesByTag(Collections.singletonList("a")))
        .thenReturn(Arrays.asList(tag("f1", "a"), tag("f2", "a")));

    assertEquals(Arrays.asList("f1", "f2"), service.getFeaturesByTag(Collections.singletonList("a")));
  }

  private FeatureTagBO tag(String featureId, String tagValue) {
    FeatureTagBO tag = new FeatureTagBO();
    tag.setFeatureId(featureId);
    tag.setTagValue(tagValue);
    return tag;
  }
}
