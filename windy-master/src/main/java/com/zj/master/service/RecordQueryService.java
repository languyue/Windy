package com.zj.master.service;

import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.model.rpc.NodeRecordStatus;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.contract.model.rpc.ResponseStatusModel.PercentStatics;
import com.zj.domain.entity.bo.feature.FeatureHistoryBO;
import com.zj.domain.entity.bo.feature.TaskRecordBO;
import com.zj.domain.entity.bo.pipeline.NodeRecordBO;
import com.zj.domain.repository.feature.IFeatureHistoryQueryRepository;
import com.zj.domain.repository.feature.ITaskRecordQueryRepository;
import com.zj.domain.repository.pipeline.INodeRecordQueryRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * @author guyuelan
 * @since 2023/5/23
 */
@Service
public class RecordQueryService {

  private final INodeRecordQueryRepository nodeRecordRepository;
  private final ITaskRecordQueryRepository taskRecordRepository;
  private final IFeatureHistoryQueryRepository featureHistoryRepository;

  public static final String FORMAT_TIPS = "任务执行状态: 成功数: %s 成功率百分比: %s";

  public RecordQueryService(INodeRecordQueryRepository nodeRecordRepository,
      ITaskRecordQueryRepository taskRecordRepository,
      IFeatureHistoryQueryRepository featureHistoryRepository) {
    this.nodeRecordRepository = nodeRecordRepository;
    this.taskRecordRepository = taskRecordRepository;
    this.featureHistoryRepository = featureHistoryRepository;
  }

  public ResponseStatusModel getTaskStatus(String taskRecordId) {
    TaskRecordBO taskRecord = taskRecordRepository.getTaskRecord(taskRecordId);
    Integer status = taskRecord.getStatus();
    ResponseStatusModel responseStatusModel = new ResponseStatusModel();
    responseStatusModel.setStatus(status);

    List<FeatureHistoryBO> histories = featureHistoryRepository.getHistoriesByTaskRecordId(
        taskRecord.getRecordId());
    long successCount = histories.stream().filter(
            history -> Objects.equals(history.getExecuteStatus(), ProcessStatus.SUCCESS.getType()))
        .count();

    PercentStatics percentStatics = new PercentStatics();
    Float percent = (successCount * 1F / histories.size()) * 100;
    percentStatics.setPercent(percent.intValue());
    responseStatusModel.setData(percentStatics);
    String msg = String.format(FORMAT_TIPS, successCount, percent);
    responseStatusModel.setMessage(msg);
    return responseStatusModel;
  }

  /**
   * 节点执行记录是 client 判断节点（含审批节点）能否继续推进的依据，
   * 出口按契约视图投影，领域 BO 的 nodeId/historyId/上下文等字段不出进程
   */
  public NodeRecordStatus getRecord(String recordId) {
    NodeRecordBO nodeRecord = nodeRecordRepository.getRecordById(recordId);
    if (Objects.isNull(nodeRecord)) {
      return null;
    }
    NodeRecordStatus nodeRecordStatus = new NodeRecordStatus();
    nodeRecordStatus.setRecordId(nodeRecord.getRecordId());
    nodeRecordStatus.setStatus(nodeRecord.getStatus());
    nodeRecordStatus.setResult(nodeRecord.getResult());
    return nodeRecordStatus;
  }
}
