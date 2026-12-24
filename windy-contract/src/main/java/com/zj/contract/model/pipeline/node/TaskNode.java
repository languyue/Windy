package com.zj.contract.model.pipeline.node;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Getter;
import lombok.Setter;

/**
 * @author guyuelan
 * @since 2022/5/23
 */
@Getter
@Setter
public class TaskNode extends BaseDispatch{
  /**
   * 流水线节点Id
   * */
  private String nodeId;

  /**
   * 服务Id
   * */
  private String serviceId;

  /**
   * 流水线节点名称
   * */
  private String name;

  /**
   * 运行记录Id
   * */
  private String recordId;

  /**
   * 流水线历史记录Id
   * */
  private String historyId;

  /**
   * 节点所属阶段Id，用于运行中回写历史当前阶段
   * */
  private String stageId;

  /**
   * 本次运行指定的分支，为空时按流水线原有绑定关系取分支
   * */
  private String branch;

  /**
   * 执行类型，默认Http
   * */
  private String executeType;

  /**
   * 触发节点执行的第三方接口信息
   * */
  private RequestContext requestContext;

  /**
   * 刷新节点任务状态的第三方接口信息
   * */
  private RefreshContext refreshContext;

  /**
   * 节点运行配置信息
   * */
  private NodeConfig nodeConfig;

  /**
   * 任务开始执行的时间点
   * */
  private Long executeTime;

  /**
   * 等待类节点的超时时间（毫秒）。由 client 在触发阶段按节点配置写入，
   * master 下发时不填该字段。
   * 不填时不出现在报文里（WireJson 会把 null 数值写成 0，client 会误判为立即超时）
   * */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Long expireTime;

  private String logId;

  /**
   * 是否指定单个 client 节点执行，不用负载均衡。git 操作的文件处理需要在同一个节点完成，
   * 所以添加这个标志（只针对 git 相关的流水线子节点，其他类型子节点不受影响）。
   * */
  private boolean requestSingle;

  /**
   * 和 requestSingle 一起使用，指定具体是哪一个 client 节点
   * */
  private String singleClientIp;

  /**
   * master 派发时写入的调用链 traceId。client 的轮询、通知发送等线程没有请求上下文，
   * 状态流转与结果上报时靠它恢复同一条链路，保证一次流水线执行三端日志可关联
   * */
  private String traceId;

  /**
   * 是否并行执行，并行节点在流水线启动时立即下发，不等待前序节点
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Boolean parallel;

  /**
   * 关联的PR记录ID（PR发布流水线）
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private String prId;

  /**
   * 只恢复状态查询、不重复执行触发动作。master 在 client 失联后重组节点时置为 true，
   * client 据此跳过 triggerRun，仅按节点配置恢复轮询/查询
   */
  @JsonInclude(JsonInclude.Include.NON_NULL)
  private Boolean queryOnly;
}
