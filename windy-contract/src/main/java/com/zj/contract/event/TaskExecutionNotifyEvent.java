package com.zj.contract.event;

import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import com.zj.contract.event.payload.ExecuteRecordPayload;
import com.zj.contract.event.payload.FeatureHistoryPayload;
import com.zj.contract.event.payload.GenerateRecordPayload;
import com.zj.contract.event.payload.NodeRecordPayload;
import com.zj.contract.event.payload.NotifyPayload;
import com.zj.contract.support.enums.NotifyType;
import com.zj.contract.support.enums.ProcessStatus;
import lombok.Data;

import java.util.Map;

/**
 * 任务执行通知事件：client 在执行流水线节点、功能用例、二方包构建等任务的过程中，
 * 向 master 上报执行记录的创建与状态更新。
 *
 * <p>跨进程事件：发送方是 client，接收方是 master 的 TaskResultNotifyRest。
 * 本次上报哪类记录由 {@link #notifyType} 决定，{@link #params} 按通知类型
 * 承载对应的执行载荷（节点记录、执行点记录、用例历史、二方包记录等）。</p>
 *
 * @author guyuelan
 * @since 2023/5/16
 */
@Data
public class TaskExecutionNotifyEvent {
  /**
   * 执行任务的日志ID
   * */
  private String logId;

  /**
   * client 接收到任务时的调用链 traceId。通知发送在独立消费线程上执行，
   * 发送时从事件恢复，保证结果上报链路能接回触发链路
   */
  private String traceId;

  /**
   * 分配任务的主节点IP
   */
  private String masterIP;

  /**
   * 执行类型
   */
  private String executeType;

  /**
   * 实际实行的client节点IP
   */
  private String clientIp;

  /**
   * 任务ID（流水线Id、用例Id、任务Id）
   */
  private String executeId;

  /**
   * 结果通知的类型
   */
  private NotifyType notifyType;

  /**
   * 任务状态
   */
  private ProcessStatus status;

  /**
   * 执行完成之后需要存储的临时上下文。这个上下文主要是为了任务的后续子任务使用，用来存储运行过程中的临时全局变量
   */
  private Map<String, Object> context;

  /**
   * 用来存放任务详细信息，具体类型由 {@link #notifyType} 决定
   */
  @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, include = JsonTypeInfo.As.PROPERTY,
      property = "notifyType")
  @JsonSubTypes({
      @JsonSubTypes.Type(value = NodeRecordPayload.class, name = "CREATE_NODE_RECORD"),
      @JsonSubTypes.Type(value = NodeRecordPayload.class, name = "UPDATE_NODE_RECORD"),
      @JsonSubTypes.Type(value = ExecuteRecordPayload.class, name = "CREATE_EXECUTE_POINT_RECORD"),
      @JsonSubTypes.Type(value = ExecuteRecordPayload.class, name = "UPDATE_EXECUTE_POINT_RECORD"),
      @JsonSubTypes.Type(value = FeatureHistoryPayload.class, name = "CREATE_FEATURE_HISTORY"),
      @JsonSubTypes.Type(value = FeatureHistoryPayload.class, name = "UPDATE_FEATURE_HISTORY"),
      @JsonSubTypes.Type(value = GenerateRecordPayload.class, name = "CREATE_GENERATE_MAVEN"),
      @JsonSubTypes.Type(value = GenerateRecordPayload.class, name = "UPDATE_GENERATE_MAVEN")})
  private NotifyPayload params;

  public TaskExecutionNotifyEvent masterIP(String masterIP) {
    this.masterIP = masterIP;
    return this;
  }

  public TaskExecutionNotifyEvent traceId(String traceId) {
    this.traceId = traceId;
    return this;
  }

  public TaskExecutionNotifyEvent executeId(String executeId) {
    this.executeId = executeId;
    return this;
  }

  public TaskExecutionNotifyEvent notifyType(NotifyType notifyType) {
    this.notifyType = notifyType;
    return this;
  }

  public TaskExecutionNotifyEvent executeType(String executeType) {
    this.executeType = executeType;
    return this;
  }

  public TaskExecutionNotifyEvent status(ProcessStatus status) {
    this.status = status;
    return this;
  }

  public TaskExecutionNotifyEvent params(NotifyPayload params) {
    this.params = params;
    return this;
  }

  public TaskExecutionNotifyEvent logId(String logId) {
    this.logId = logId;
    return this;
  }

  public TaskExecutionNotifyEvent clientIp(String clientIp) {
    this.clientIp = clientIp;
    return this;
  }

  public TaskExecutionNotifyEvent context(Map<String, Object> context) {
    this.context = context;
    return this;
  }
}
