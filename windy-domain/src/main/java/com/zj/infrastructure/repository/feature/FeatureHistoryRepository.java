package com.zj.infrastructure.repository.feature;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.infrastructure.entity.po.feature.FeatureHistory;
import com.zj.infrastructure.mapper.feature.FeatureHistoryMapper;
import com.zj.domain.repository.feature.IExecuteRecordCommandRepository;
import com.zj.domain.repository.feature.IFeatureHistoryCommandRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
@Slf4j
@Repository
public class FeatureHistoryRepository extends
    ServiceImpl<FeatureHistoryMapper, FeatureHistory> implements IFeatureHistoryCommandRepository {

  /**
   * 单次 IN 删除的 ID 数量上限，避免历史记录很多时 SQL 参数超限
   */
  private static final int DELETE_BATCH_SIZE = 200;

  private final IExecuteRecordCommandRepository executeRecordRepository;

  public FeatureHistoryRepository(IExecuteRecordCommandRepository executeRecordRepository) {
    this.executeRecordRepository = executeRecordRepository;
  }

  @Override
  public FeatureHistoryBO getFeatureHistory(String historyId) {
    FeatureHistory featureHistory = getOne(
        Wrappers.lambdaQuery(FeatureHistory.class).eq(FeatureHistory::getHistoryId, historyId));

    return OrikaUtil.convert(featureHistory, FeatureHistoryBO.class);
  }

  @Override
  public List<FeatureHistoryBO> featureHistories(String featureId) {
    List<FeatureHistory> featureHistories = list(
        Wrappers.lambdaQuery(FeatureHistory.class).eq(FeatureHistory::getFeatureId, featureId)
            .orderByDesc(FeatureHistory::getCreateTime));

    if (CollectionUtils.isEmpty(featureHistories)) {
      return Collections.emptyList();
    }

    return featureHistories.stream()
        .map(history -> OrikaUtil.convert(history, FeatureHistoryBO.class))
        .collect(Collectors.toList());
  }

  @Override
  public boolean saveHistory(FeatureHistoryBO featureHistory) {
    FeatureHistory history = OrikaUtil.convert(featureHistory, FeatureHistory.class);
    long dateNow = System.currentTimeMillis();
    history.setCreateTime(dateNow);
    history.setUpdateTime(dateNow);
    return save(history);
  }

  @Override
  public boolean deleteHistory(String historyId) {
    boolean deleteRecode = executeRecordRepository.deleteByHistoryId(historyId);
    boolean result = remove(
        Wrappers.lambdaQuery(FeatureHistory.class).eq(FeatureHistory::getHistoryId, historyId));
    log.info("delete recode={} delete history={}", deleteRecode, result);
    return result && deleteRecode;
  }

  @Override
  public boolean batchDeleteHistory(List<String> historyIds) {
    if (CollectionUtils.isEmpty(historyIds)) {
      return true;
    }
    boolean deleteRecode = executeRecordRepository.batchDeleteByHistoryId(historyIds);
    boolean result = remove(
        Wrappers.lambdaQuery(FeatureHistory.class).in(FeatureHistory::getHistoryId, historyIds));
    log.info("batch delete histories={} recode={} history={}", historyIds.size(), deleteRecode, result);
    return result && deleteRecode;
  }

  @Override
  public List<FeatureHistoryBO> getHistoriesByTaskRecordId(String taskRecordId) {
    List<FeatureHistory> histories = list(
        Wrappers.lambdaQuery(FeatureHistory.class).eq(FeatureHistory::getRecordId, taskRecordId));
    if (CollectionUtils.isEmpty(histories)) {
      return Collections.emptyList();
    }

    return histories.stream().map(history -> OrikaUtil.convert(history, FeatureHistoryBO.class))
        .collect(Collectors.toList());
  }

  @Override
  public boolean deleteByRecordId(String taskRecordId) {
    List<FeatureHistory> histories = list(Wrappers.lambdaQuery(FeatureHistory.class)
            .eq(FeatureHistory::getRecordId, taskRecordId));
    if (CollectionUtils.isEmpty(histories)) {
      return false;
    }
    List<String> historyIds = histories.stream().map(FeatureHistory::getHistoryId)
        .collect(Collectors.toList());
    boolean deleteRecode = executeRecordRepository.batchDeleteByHistoryId(historyIds);
    boolean result = remove(
        Wrappers.lambdaQuery(FeatureHistory.class).in(FeatureHistory::getHistoryId, historyIds));
    log.info("delete testCase history  testcaseId={} history={} recode={} delete ", taskRecordId,
        result, deleteRecode);
    return result && deleteRecode;
  }

  @Override
  public boolean deleteByRecordIds(List<String> taskRecordIds) {
    if (CollectionUtils.isEmpty(taskRecordIds)) {
      return true;
    }
    // 记录不存在时视为已删除（幂等），SQL 异常会向上抛出触发事务回滚
    for (int i = 0; i < taskRecordIds.size(); i += DELETE_BATCH_SIZE) {
      List<String> batchRecordIds = taskRecordIds.subList(i,
          Math.min(i + DELETE_BATCH_SIZE, taskRecordIds.size()));
      List<FeatureHistory> histories = list(Wrappers.lambdaQuery(FeatureHistory.class)
          .in(FeatureHistory::getRecordId, batchRecordIds));
      if (CollectionUtils.isEmpty(histories)) {
        continue;
      }
      List<String> historyIds = histories.stream().map(FeatureHistory::getHistoryId)
          .collect(Collectors.toList());
      for (int j = 0; j < historyIds.size(); j += DELETE_BATCH_SIZE) {
        List<String> batchHistoryIds = historyIds.subList(j,
            Math.min(j + DELETE_BATCH_SIZE, historyIds.size()));
        boolean recordDeleted = executeRecordRepository.batchDeleteByHistoryId(batchHistoryIds);
        log.info("delete execute record batch size={} recordDeleted={}", batchHistoryIds.size(),
            recordDeleted);
      }
      boolean historyDeleted = remove(Wrappers.lambdaQuery(FeatureHistory.class)
          .in(FeatureHistory::getRecordId, batchRecordIds));
      log.info("delete feature history by task records size={} historyDeleted={}",
          batchRecordIds.size(), historyDeleted);
    }
    return true;
  }

  @Override
  public boolean deleteByFeatureIds(List<String> featureIds) {
    if (CollectionUtils.isEmpty(featureIds)) {
      return true;
    }
    List<String> historyIds = queryHistoryIdsByFeatureIds(featureIds);
    if (CollectionUtils.isEmpty(historyIds)) {
      return true;
    }
    boolean allRemoved = true;
    for (int i = 0; i < historyIds.size(); i += DELETE_BATCH_SIZE) {
      List<String> batchIds = historyIds.subList(i,
          Math.min(i + DELETE_BATCH_SIZE, historyIds.size()));
      boolean recordDeleted = executeRecordRepository.batchDeleteByHistoryId(batchIds);
      boolean historyDeleted = remove(
          Wrappers.lambdaQuery(FeatureHistory.class).in(FeatureHistory::getHistoryId, batchIds));
      log.info("delete feature history batch size={} recordDeleted={} historyDeleted={}",
          batchIds.size(), recordDeleted, historyDeleted);
      allRemoved = allRemoved && historyDeleted;
    }
    return allRemoved;
  }

  private List<String> queryHistoryIdsByFeatureIds(List<String> featureIds) {
    List<String> historyIds = new ArrayList<>();
    for (int i = 0; i < featureIds.size(); i += DELETE_BATCH_SIZE) {
      List<String> batchFeatureIds = featureIds.subList(i,
          Math.min(i + DELETE_BATCH_SIZE, featureIds.size()));
      list(Wrappers.lambdaQuery(FeatureHistory.class)
          .in(FeatureHistory::getFeatureId, batchFeatureIds))
          .forEach(history -> historyIds.add(history.getHistoryId()));
    }
    return historyIds;
  }

  @Override
  public boolean updateStatus(String historyId, int status) {
    FeatureHistory featureHistory = new FeatureHistory();
    featureHistory.setHistoryId(historyId);
    featureHistory.setExecuteStatus(status);
    featureHistory.setUpdateTime(System.currentTimeMillis());
    return update(featureHistory,
        Wrappers.lambdaUpdate(FeatureHistory.class).eq(FeatureHistory::getHistoryId, historyId));
  }

  @Override
  public boolean stopTaskFeatures(String taskRecordId, ProcessStatus processStatus) {
    FeatureHistory featureHistory = new FeatureHistory();
    featureHistory.setExecuteStatus(processStatus.getType());
    featureHistory.setUpdateTime(System.currentTimeMillis());
    return update(featureHistory,
        Wrappers.lambdaUpdate(FeatureHistory.class).eq(FeatureHistory::getRecordId, taskRecordId)
            .eq(FeatureHistory::getExecuteStatus, ProcessStatus.RUNNING.getType()));
  }

  @Override
  public List<FeatureHistoryBO> getOldFeatureHistory(long queryTime) {
    List<FeatureHistory> histories = list(Wrappers.lambdaQuery(FeatureHistory.class).le(FeatureHistory::getCreateTime, queryTime));
    return OrikaUtil.convertList(histories, FeatureHistoryBO.class);
  }
}
