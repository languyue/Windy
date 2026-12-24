package com.zj.client.handler.pipeline.executer;

import com.zj.client.handler.notify.ITaskExecutionNotify;
import com.zj.client.handler.pipeline.executer.intercept.INodeExecuteInterceptor;
import com.zj.client.handler.pipeline.executer.notify.PipelineEventFactory;
import com.zj.client.handler.pipeline.executer.trigger.INodeTrigger;
import com.zj.client.handler.pipeline.executer.vo.PipelineStatusEvent;
import com.zj.contract.model.pipeline.node.TaskNode;
import com.zj.contract.event.payload.NodeRecordPayload;
import com.zj.client.utils.ExceptionUtils;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import com.zj.contract.support.exception.ErrorCode;
import com.zj.contract.support.exception.ExecuteException;
import com.zj.contract.support.NodeContextKeys;
import com.zj.common.id.UniqueIdService;
import com.zj.contract.event.TaskExecutionNotifyEvent;
import com.zj.contract.model.pipeline.node.RequestContext;
import com.zj.common.utils.IpUtils;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * @author guyuelan
 * @since 2023/3/30
 */
@Slf4j
@Component
public class NodeExecutor {

  public static final String TRIGGER_TASK_ERROR = "trigger task error";
  private final List<INodeExecuteInterceptor> interceptors;
  private final Map<String, INodeTrigger<?>> triggerMap;
  private final UniqueIdService uniqueIdService;
  private final ITaskExecutionNotify resultEventNotify;

  public NodeExecutor(List<INodeExecuteInterceptor> interceptors, List<INodeTrigger<?>> invokers,
      UniqueIdService uniqueIdService, ITaskExecutionNotify resultEventNotify) {
    this.interceptors = interceptors;
    triggerMap = invokers.stream()
        .collect(Collectors.toMap(invoker -> invoker.type().name(), invoker -> invoker));
    this.uniqueIdService = uniqueIdService;
    this.resultEventNotify = resultEventNotify;
  }

  /**
   * 单个节点的执行逻辑主要涉及记录状态、调用第三方接口、查询任务状态（拦截器中实现）
   */
  public void runNodeTask(String historyId, TaskNode node) {
    log.info("start run task historyId={}", historyId);
    AtomicReference<ProcessStatus> statusAtomic = new AtomicReference<>(ProcessStatus.RUNNING);
    List<String> errorMsg = Collections.singletonList(TRIGGER_TASK_ERROR);
    String recordId = StringUtils.isNotBlank(node.getRecordId()) ? node.getRecordId()
        : uniqueIdService.getUniqueId();
    try {
      node.setRecordId(recordId);
      interceptors.forEach(interceptor -> interceptor.before(node));

      saveNodeRecord(historyId, node, recordId, statusAtomic);

      INodeTrigger<?> nodeTrigger = triggerMap.get(node.getExecuteType());
      if (Objects.isNull(nodeTrigger)) {
        throw new ExecuteException(ErrorCode.UNKNOWN_EXECUTE_TYPE);
      }

      if (Boolean.TRUE.equals(node.getQueryOnly())) {
        //续查恢复：master 已从续查上下文重建节点，只需进入状态查询，不能重复触发主请求
        log.info("queryOnly node, skip trigger run recordId={} executeType={}", recordId,
            node.getExecuteType());
      } else {
        runTrigger(nodeTrigger, node);
        notifyResumeContext(nodeTrigger, node, historyId, recordId);
      }
    } catch (ExecuteException executeException) {
      statusAtomic.set(ProcessStatus.FAIL);
      errorMsg = Collections.singletonList(executeException.getMessage());
    } catch (Exception e) {
      log.error("execute pipeline node error recordId={}", recordId, e);
      //如果请求失败则直接流水线终止
      statusAtomic.set(ProcessStatus.FAIL);
      errorMsg = ExceptionUtils.getErrorMsg(e);
    }

    notifyNodeEvent(node, statusAtomic.get(), errorMsg);

    interceptors.forEach(interceptor -> interceptor.after(node, statusAtomic.get()));
  }

  /**
   * 上下文的具体类型由请求报文里的判别符决定，接口层无法用通配符表达，转换集中在此一处
   */
  @SuppressWarnings("unchecked")
  private static void runTrigger(INodeTrigger<?> trigger, TaskNode taskNode) throws Exception {
    RequestContext context = taskNode.getRequestContext();
    ((INodeTrigger<RequestContext>) trigger).triggerRun(context, taskNode);
  }

  private void saveNodeRecord(String historyId, TaskNode node, String recordId,
      AtomicReference<ProcessStatus> statusAtomic) {
    long currentTimeMillis = System.currentTimeMillis();
    NodeRecordPayload taskNodeRecord = new NodeRecordPayload();
    taskNodeRecord.setHistoryId(historyId);
    taskNodeRecord.setRecordId(recordId);
    taskNodeRecord.setStatus(statusAtomic.get().getType());
    taskNodeRecord.setNodeId(node.getNodeId());
    taskNodeRecord.setCreateTime(currentTimeMillis);
    taskNodeRecord.setUpdateTime(currentTimeMillis);

    TaskExecutionNotifyEvent resultEvent = new TaskExecutionNotifyEvent().executeId(recordId)
        .notifyType(NotifyType.CREATE_NODE_RECORD)
        .status(ProcessStatus.RUNNING)
        .params(taskNodeRecord)
        .masterIP(node.getMasterIp())
        .clientIp(IpUtils.getLocalIP())
        .logId(node.getLogId());
    resultEventNotify.submit(resultEvent);
  }


  /**
   * 将触发器构建的续查上下文回传给 master 持久化，client 失联后可据此只恢复状态查询
   */
  private void notifyResumeContext(INodeTrigger<?> trigger, TaskNode node, String historyId,
      String recordId) {
    try {
      Map<String, Object> queryContext = trigger.queryContext(node);
      if (Objects.isNull(queryContext) || queryContext.isEmpty()) {
        return;
      }
      long now = System.currentTimeMillis();
      NodeRecordPayload payload = new NodeRecordPayload();
      payload.setHistoryId(historyId);
      payload.setRecordId(recordId);
      payload.setNodeId(node.getNodeId());
      payload.setStatus(ProcessStatus.RUNNING.getType());
      payload.setCreateTime(now);
      payload.setUpdateTime(now);

      TaskExecutionNotifyEvent event = new TaskExecutionNotifyEvent().executeId(recordId)
          .notifyType(NotifyType.UPDATE_NODE_RECORD)
          .status(ProcessStatus.RUNNING)
          .executeType(node.getExecuteType())
          .params(payload)
          .context(Collections.singletonMap(NodeContextKeys.RESUME_CONTEXT, queryContext))
          .masterIP(node.getMasterIp())
          .clientIp(IpUtils.getLocalIP())
          .logId(node.getLogId());
      resultEventNotify.submit(event);
    } catch (Exception e) {
      log.warn("build resume context error recordId={}", recordId, e);
    }
  }

  private void notifyNodeEvent(TaskNode node, ProcessStatus status, List<String> errorMsg) {
    log.info("shutdown pipeline recordId={}", node.getRecordId());
    if (!status.isFailStatus()) {
      return;
    }
    PipelineStatusEvent event = PipelineStatusEvent.builder().taskNode(node).processStatus(status)
        .errorMsg(errorMsg).build();
    PipelineEventFactory.sendNotifyEvent(event);
  }
}
