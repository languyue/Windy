package com.zj.infrastructure.repository.feature;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.model.rpc.PageSize;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.entity.enums.TaskRecordType;
import com.zj.infrastructure.entity.po.feature.TaskRecord;
import com.zj.infrastructure.mapper.feature.TaskRecordMapper;
import com.zj.domain.repository.feature.ITaskRecordCommandRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Repository;
import org.springframework.util.CollectionUtils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/5/17
 */
@Slf4j
@Repository
public class TaskRecordRepository extends ServiceImpl<TaskRecordMapper, TaskRecord> implements
    ITaskRecordCommandRepository {

  /**
   * 单次 IN 删除的 ID 数量上限，避免记录很多时 SQL 参数超限
   */
  private static final int DELETE_BATCH_SIZE = 200;

  @Override
  public boolean save(TaskRecordBO taskRecordBO) {
    TaskRecord taskRecord = convertTaskRecord(taskRecordBO);
    long dateNow = System.currentTimeMillis();
    taskRecord.setCreateTime(dateNow);
    taskRecord.setUpdateTime(dateNow);
    return save(taskRecord);
  }

  @Override
  public boolean updateRecordStatus(String recordId, int status) {
    TaskRecord taskRecord = new TaskRecord();
    taskRecord.setRecordId(recordId);
    taskRecord.setStatus(status);
    taskRecord.setUpdateTime(System.currentTimeMillis());
    return saveOrUpdate(taskRecord, Wrappers.lambdaUpdate(TaskRecord.class).eq(TaskRecord::getRecordId, recordId));
  }

  @Override
  public boolean updateRecordStatusAndPercent(String recordId, Integer status, int percent) {
    TaskRecord taskRecord = new TaskRecord();
    taskRecord.setRecordId(recordId);
    taskRecord.setStatus(status);
    taskRecord.setPercent(percent);
    taskRecord.setUpdateTime(System.currentTimeMillis());
    return saveOrUpdate(taskRecord, Wrappers.lambdaUpdate(TaskRecord.class).eq(TaskRecord::getRecordId, recordId));
  }

  @Override
  public PageSize<TaskRecordBO> getTaskRecordPage(Integer pageNum, Integer size, String userId) {
    IPage<TaskRecord> page = new Page<>(pageNum, size);
    IPage<TaskRecord> recordIPage = page(page, Wrappers.lambdaQuery(TaskRecord.class)
            .eq(TaskRecord::getUserId, userId)
            .eq(TaskRecord::getType, TaskRecordType.FEATURE_TASK.getType()).orderByDesc(TaskRecord::getUpdateTime));
    return convertRecordPage(recordIPage);
  }

  @Override
  public TaskRecordBO getTaskRecord(String recordId) {
    TaskRecord taskRecord = getOne(
        Wrappers.lambdaQuery(TaskRecord.class).eq(TaskRecord::getRecordId, recordId));
    return convertTaskRecordBO(taskRecord);
  }

  @Override
  public boolean deleteTaskRecord(String recordId) {
    return remove(Wrappers.lambdaQuery(TaskRecord.class).eq(TaskRecord::getRecordId, recordId));
  }

  @Override
  public boolean batchDeleteTaskRecords(List<String> recordIds) {
    if (CollectionUtils.isEmpty(recordIds)) {
      return true;
    }
    // 记录不存在时视为已删除（幂等），SQL 异常会向上抛出触发事务回滚
    for (int i = 0; i < recordIds.size(); i += DELETE_BATCH_SIZE) {
      List<String> batchIds = recordIds.subList(i,
          Math.min(i + DELETE_BATCH_SIZE, recordIds.size()));
      boolean removed = remove(
          Wrappers.lambdaQuery(TaskRecord.class).in(TaskRecord::getRecordId, batchIds));
      log.info("batch delete task records size={} removed={}", batchIds.size(), removed);
    }
    return true;
  }

  @Override
  public List<TaskRecordBO> getTaskRecordsByIds(List<String> recordIds) {
    if (CollectionUtils.isEmpty(recordIds)) {
      return Collections.emptyList();
    }
    List<TaskRecord> taskRecords = new ArrayList<>();
    for (int i = 0; i < recordIds.size(); i += DELETE_BATCH_SIZE) {
      List<String> batchIds = recordIds.subList(i,
          Math.min(i + DELETE_BATCH_SIZE, recordIds.size()));
      taskRecords.addAll(list(
          Wrappers.lambdaQuery(TaskRecord.class).in(TaskRecord::getRecordId, batchIds)));
    }
    return convertTaskRecordBOList(taskRecords);
  }

  @Override
  public List<TaskRecordBO> getTaskRecords(String taskId) {
    List<TaskRecord> taskRecords = list(
        Wrappers.lambdaQuery(TaskRecord.class).eq(TaskRecord::getTaskId, taskId)
            .orderByDesc(TaskRecord::getCreateTime));
    return convertTaskRecordBOList(taskRecords);
  }

  @Override
  public List<TaskRecordBO> getOldTaskRecord(long oldTime) {
    List<TaskRecord> taskRecordList = list(Wrappers.lambdaQuery(TaskRecord.class).le(TaskRecord::getCreateTime, oldTime));
    return convertTaskRecordBOList(taskRecordList);
  }

  @Override
  public TaskRecordBO getTaskRecordByTrigger(String triggerId) {
    TaskRecord taskRecord = getOne(
            Wrappers.lambdaQuery(TaskRecord.class).eq(TaskRecord::getTriggerId, triggerId));
    return convertTaskRecordBO(taskRecord);
  }

  @Override
  public PageSize<TaskRecordBO> getTriggerTaskRecords(String triggerId, Integer pageNum, Integer size) {
    IPage<TaskRecord> page = new Page<>(pageNum, size);
    IPage<TaskRecord> recordIPage = page(page,
            Wrappers.lambdaQuery(TaskRecord.class).eq(TaskRecord::getTriggerId, triggerId).orderByDesc(TaskRecord::getCreateTime));
      return convertRecordPage(recordIPage);
  }

  private static PageSize<TaskRecordBO> convertRecordPage(IPage<TaskRecord> recordIPage) {
    List<TaskRecordBO> list = convertTaskRecordBOList(recordIPage.getRecords());
    list = list.stream().peek(taskRecord -> {
      String desc = ProcessStatus.exchange(taskRecord.getStatus()).getDesc();
      taskRecord.setStatusName(desc);
    }).collect(Collectors.toList());

    PageSize<TaskRecordBO> recordDtoPage = new PageSize<>();
    recordDtoPage.setTotal(recordIPage.getTotal());
    recordDtoPage.setData(list);
    return recordDtoPage;
  }

  private static List<TaskRecordBO> convertTaskRecordBOList(List<TaskRecord> taskRecords) {
    return taskRecords.stream().map(TaskRecordRepository::convertTaskRecordBO)
            .collect(Collectors.toList());
  }

  private static TaskRecord convertTaskRecord(TaskRecordBO taskRecordBO) {
    return OrikaUtil.convert(taskRecordBO, TaskRecord.class);
  }

  private static TaskRecordBO convertTaskRecordBO(TaskRecord taskRecord) {
    if (Objects.isNull(taskRecord)) {
      return null;
    }
    return OrikaUtil.convert(taskRecord, TaskRecordBO.class);
  }
}
