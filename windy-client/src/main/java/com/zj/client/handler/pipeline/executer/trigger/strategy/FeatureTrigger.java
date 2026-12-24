package com.zj.client.handler.pipeline.executer.trigger.strategy;

import com.fasterxml.jackson.core.type.TypeReference;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.QueryResponseModel;
import com.zj.contract.model.pipeline.node.RefreshContext;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.common.enums.ExecuteType;
import com.zj.contract.support.enums.LogType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ExecuteException;
import com.zj.contract.support.NodeContextKeys;
import com.zj.contract.model.dispatch.DispatchTaskModel;
import com.zj.contract.model.dispatch.FeatureDispatchResult;
import com.zj.contract.support.json.ContractJson;
import com.zj.contract.model.pipeline.node.FeatureContext;
import com.zj.contract.model.rpc.ResponseStatusModel;
import com.zj.contract.model.rpc.ResponseStatusModel.PercentStatics;
import com.zj.contract.rpc.IMasterCallback;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang.StringUtils;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 用例执行处理
 * @author guyuelan
 * @since 2023/5/9
 */
@Slf4j
@Component
public class FeatureTrigger implements INodeTrigger<FeatureContext> {
  public static final String TASK_TIPS = "pipeline feature task";
  private final IMasterCallback masterInvoker;
  public FeatureTrigger(IMasterCallback masterInvoker) {
    this.masterInvoker = masterInvoker;
  }

  @Override
  public ExecuteType type() {
    return ExecuteType.TEST;
  }

  @Override
  public void triggerRun(FeatureContext context, TaskNode taskNode) {
    log.info("start run feature recordId={} taskId={}", taskNode.getRecordId(), context.getTaskId());
    String taskId = context.getTaskId();
    DispatchTaskModel task = new DispatchTaskModel();
    task.setSourceIds(Collections.singletonList(taskId));
    task.setSourceName(TASK_TIPS);
    task.setType(LogType.FEATURE_TASK.getType());
    task.setTriggerIds(Collections.singletonList(taskNode.getRecordId()));
    FeatureDispatchResult dispatchResult = masterInvoker.runFeatureTask(task);
    log.info("get TestFeatureInvoker triggerRun recordId= {}", dispatchResult.getRecordId());

    //触发任务执行，将任务的记录Id传递给刷新动作
    if (!dispatchResult.accepted() || StringUtils.isBlank(dispatchResult.getRecordId())) {
      throw new ExecuteException("pipeline trigger feature task error");
    }
    taskNode.getRefreshContext().setRecordId(dispatchResult.getRecordId());
  }

  @Override
  public QueryResponseModel queryStatus(RefreshContext refreshContext, TaskNode taskNode) {
    QueryResponseModel queryResponseModel = new QueryResponseModel();
    try {
      log.info("get refresh url ={}", refreshContext.getUrl());
      ResponseStatusModel responseStatusModel = masterInvoker.getFeatureTaskStatus(refreshContext.getRecordId());
      if (Objects.isNull(responseStatusModel)) {
        log.info("get TestFeatureInvoker result recordId={} result=null", refreshContext.getRecordId());
        queryResponseModel.setStatus(ProcessStatus.FAIL.getType());
        queryResponseModel.setMessage(Collections.singletonList("request http error"));
        return queryResponseModel;
      }
      log.info("get TestFeatureInvoker result recordId={} status={} percent={}", refreshContext.getRecordId(),
          responseStatusModel.getStatus(),
          Objects.isNull(responseStatusModel.getData()) ? null : responseStatusModel.getData().getPercent());

      return toQueryResponse(responseStatusModel);
    } catch (Exception e) {
      log.error("request dispatch task error", e);
      queryResponseModel.setStatus(ProcessStatus.FAIL.getType());
      queryResponseModel.setMessage(getErrorMsg(e));
    }
    return queryResponseModel;
  }

  @Override
  public Map<String, Object> queryContext(TaskNode taskNode) {
    RefreshContext refreshContext = Objects.isNull(taskNode) ? null : taskNode.getRefreshContext();
    if (Objects.isNull(refreshContext) || StringUtils.isBlank(refreshContext.getRecordId())) {
      return null;
    }
    Map<String, Object> resumeContext = new LinkedHashMap<>();
    resumeContext.put(NodeContextKeys.TYPE, NodeContextKeys.TYPE_TEST);
    resumeContext.put(NodeContextKeys.REFRESH_RECORD_ID, refreshContext.getRecordId());
    return resumeContext;
  }

  private QueryResponseModel toQueryResponse(ResponseStatusModel responseStatusModel) {
    QueryResponseModel queryResponseModel = new QueryResponseModel();
    queryResponseModel.setStatus(responseStatusModel.getStatus());
    // 历史报文里 message 是单个字符串，落到 QueryResponseModel 的列表字段时按逗号拆分
    if (StringUtils.isNotBlank(responseStatusModel.getMessage())) {
      queryResponseModel.setMessage(Arrays.asList(responseStatusModel.getMessage().split(",")));
    }
    // 执行进度作为断言比较的输入，统一成 Map 结构
    PercentStatics percentStatics = responseStatusModel.getData();
    if (Objects.nonNull(percentStatics)) {
      queryResponseModel.setData(ContractJson.convert(percentStatics,
          new TypeReference<Map<String, Object>>() { }));
    }
    return queryResponseModel;
  }

  private List<String> getErrorMsg(Exception exception) {
    List<String> msg = new ArrayList<>();
    msg.add("trigger node task error: " + exception.toString());
    for (StackTraceElement element : exception.getStackTrace()) {
      msg.add(element.toString());
    }
    return msg;
  }
}
