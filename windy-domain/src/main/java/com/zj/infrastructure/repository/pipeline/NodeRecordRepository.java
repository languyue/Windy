package com.zj.infrastructure.repository.pipeline;

import com.zj.contract.support.json.ContractJson;
import com.fasterxml.jackson.core.type.TypeReference;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.common.utils.OrikaUtil;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.infrastructure.entity.po.pipeline.NodeRecord;
import com.zj.infrastructure.mapper.pipeline.NodeRecordMapper;
import com.zj.domain.repository.pipeline.INodeRecordCommandRepository;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Repository;

/**
 * @author guyuelan
 * @since 2023/5/15
 */
@Slf4j
@Repository
public class NodeRecordRepository extends ServiceImpl<NodeRecordMapper, NodeRecord> implements
    INodeRecordCommandRepository {

  @Override
  public boolean saveNodeRecord(NodeRecordBO nodeRecordBO) {
    NodeRecord nodeRecord = convertNodeRecord(nodeRecordBO);
    long dateNow = System.currentTimeMillis();
    nodeRecord.setUpdateTime(dateNow);
    nodeRecord.setCreateTime(dateNow);
    return save(nodeRecord);
  }

  @Override
  public boolean updateNodeRecord(NodeRecordBO nodeRecordBO) {
    NodeRecord nodeRecord = convertNodeRecord(nodeRecordBO);
    nodeRecord.setUpdateTime(System.currentTimeMillis());
    return update(nodeRecord, Wrappers.lambdaUpdate(NodeRecord.class)
        .eq(NodeRecord::getRecordId, nodeRecord.getRecordId()));
  }

  @Override
  public boolean updateNodeRecordStatus(String recordId, Integer type, List<String> messageList) {
    NodeRecordBO nodeRecord = new NodeRecordBO();
    nodeRecord.setStatus(type);
    nodeRecord.setRecordId(recordId);
    nodeRecord.setResult(messageList);
    return updateNodeRecord(nodeRecord);
  }

  @Override
  public List<NodeRecordBO> getRecordsByHistoryId(String pipelineHistoryId) {
    List<NodeRecord> nodeRecords = list(
        Wrappers.lambdaQuery(NodeRecord.class).eq(NodeRecord::getHistoryId, pipelineHistoryId));
    return nodeRecords.stream().map(NodeRecordRepository::convertNodeRecordBO).collect(Collectors.toList());
  }

  @Override
  public List<NodeRecordBO> listRecordsByHistoryIds(List<String> pipelineHistoryIds) {
    if (CollectionUtils.isEmpty(pipelineHistoryIds)) {
      return Collections.emptyList();
    }
    // 进度聚合只需要状态字段，不加载执行日志与上下文等大字段
    List<NodeRecord> nodeRecords = list(
        Wrappers.lambdaQuery(NodeRecord.class)
            .select(NodeRecord::getHistoryId, NodeRecord::getNodeId, NodeRecord::getStatus)
            .in(NodeRecord::getHistoryId, pipelineHistoryIds));
    return nodeRecords.stream().map(NodeRecordRepository::convertNodeRecordBO)
        .collect(Collectors.toList());
  }

  @Override
  public NodeRecordBO getRecordById(String nodeRecordId) {
    NodeRecord nodeRecord = getOne(
        Wrappers.lambdaQuery(NodeRecord.class).eq(NodeRecord::getRecordId, nodeRecordId));
    return convertNodeRecordBO(nodeRecord);
  }

  @Override
  public NodeRecordBO getRecordsByNodeIdAndHistory(String pipelineHistoryId, String nodeId) {
    NodeRecord nodeRecord = getOne(
        Wrappers.lambdaQuery(NodeRecord.class).eq(NodeRecord::getHistoryId, pipelineHistoryId)
            .eq(NodeRecord::getNodeId, nodeId));
    return convertNodeRecordBO(nodeRecord);
  }

  @Override
  public List<NodeRecordBO> listNodeRecordsBetween(long startTime, long endTime) {
    List<NodeRecord> nodeRecords = list(
        Wrappers.lambdaQuery(NodeRecord.class).ge(NodeRecord::getCreateTime, startTime)
            .lt(NodeRecord::getCreateTime, endTime));
    if (CollectionUtils.isEmpty(nodeRecords)) {
      return Collections.emptyList();
    }
    return nodeRecords.stream().map(NodeRecordRepository::convertNodeRecordBO)
        .collect(Collectors.toList());
  }

  @Override
  public void updateRunningNodeStatus(String historyId, ProcessStatus processStatus) {
    NodeRecord nodeRecord = new NodeRecord();
    nodeRecord.setStatus(processStatus.getType());
    nodeRecord.setRecordResult(ContractJson.write(Collections.singleton(processStatus.getDesc())));
    nodeRecord.setUpdateTime(System.currentTimeMillis());
    update(nodeRecord,
        Wrappers.lambdaUpdate(NodeRecord.class).eq(NodeRecord::getHistoryId, historyId)
            .eq(NodeRecord::getStatus, ProcessStatus.RUNNING.getType()));
  }

  @Override
  public boolean resetNodeRecord(String historyId, String nodeId, String recordId, Integer status) {
    if (StringUtils.isBlank(historyId) || StringUtils.isBlank(nodeId) || StringUtils.isBlank(recordId)) {
      return false;
    }
    // update(entity, wrapper) 会显式写入空串清掉旧结果与上下文，避免复用记录时残留上一轮数据
    NodeRecord nodeRecord = new NodeRecord();
    nodeRecord.setRecordId(recordId);
    nodeRecord.setStatus(status);
    nodeRecord.setRecordResult("");
    nodeRecord.setContext("");
    nodeRecord.setUpdateTime(System.currentTimeMillis());
    return update(nodeRecord, Wrappers.lambdaUpdate(NodeRecord.class)
        .eq(NodeRecord::getHistoryId, historyId).eq(NodeRecord::getNodeId, nodeId));
  }

  @Override
  public boolean deleteRecordByHistoryAndNodeIds(String historyId, List<String> nodeIds) {
    if (StringUtils.isBlank(historyId) || CollectionUtils.isEmpty(nodeIds)) {
      return false;
    }
    return remove(Wrappers.lambdaQuery(NodeRecord.class).eq(NodeRecord::getHistoryId, historyId)
        .in(NodeRecord::getNodeId, nodeIds));
  }

  @Override
  public boolean deleteRecordByHistoryId(String historyId) {
    return remove(Wrappers.lambdaQuery(NodeRecord.class).eq(NodeRecord::getHistoryId, historyId));
  }

  @Override
  public boolean deleteRecordByNodeId(List<String> nodeIds) {
    if (CollectionUtils.isEmpty(nodeIds)) {
      return false;
    }
    return remove(Wrappers.lambdaQuery(NodeRecord.class).in(NodeRecord::getNodeId, nodeIds));
  }

  private static NodeRecord convertNodeRecord(NodeRecordBO nodeRecordBO) {
    NodeRecord nodeRecord = OrikaUtil.convert(nodeRecordBO, NodeRecord.class);

    nodeRecord.setRecordResult(ContractJson.write(nodeRecordBO.getResult()));
    nodeRecord.setContext(ContractJson.write(nodeRecordBO.getPipelineContext()));
    return nodeRecord;
  }

  private static NodeRecordBO convertNodeRecordBO(NodeRecord nodeRecord) {
    if (Objects.isNull(nodeRecord)) {
      return null;
    }
    NodeRecordBO nodeRecordBO = OrikaUtil.convert(nodeRecord, NodeRecordBO.class);
    Optional.ofNullable(nodeRecord.getRecordResult()).ifPresent(result ->
            nodeRecordBO.setResult(ContractJson.readList(result, String.class)));
    Optional.ofNullable(nodeRecord.getContext()).ifPresent(context ->
            nodeRecordBO.setPipelineContext(ContractJson.read(context,
                    new TypeReference<Map<String, Object>>() {
                    })));
    return nodeRecordBO;
  }
}
